package com.inssaprova.app

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

internal enum class CommercialAccess {
    AUTHORIZED,
    PAYMENT_REQUIRED,
    LICENSE_REVOKED,
    LOGIN_REQUIRED,
    SESSION_INVALID,
    PERMISSION_ERROR,
    OFFLINE,
    SERVER_UNAVAILABLE
}

internal data class CommercialUser(
    val uid: String,
    val emailVerified: Boolean,
)

internal data class CommercialToken(
    val signInProvider: String?,
    val email: String?,
    val emailVerified: Boolean?,
)

internal data class CommercialGrant(
    val exists: Boolean,
    val active: Boolean,
    val expiresAt: Long?,
)

internal enum class CommercialFailure {
    NETWORK,
    QUOTA,
    SERVER,
    PERMISSION,
    UNAUTHENTICATED,
    UNKNOWN,
}

internal class CommercialSourceException(
    val failure: CommercialFailure,
    cause: Throwable? = null,
) : Exception(cause)

internal interface CommercialAuth {
    fun currentUser(): CommercialUser?
    suspend fun token(forceRefresh: Boolean): CommercialToken?
}

internal interface CommercialGrantSource {
    suspend fun grant(uid: String): CommercialGrant
}

private class FirebaseCommercialAuth : CommercialAuth {
    private val auth = FirebaseAuth.getInstance()

    override fun currentUser(): CommercialUser? = auth.currentUser?.let {
        CommercialUser(it.uid, it.isEmailVerified)
    }

    override suspend fun token(forceRefresh: Boolean): CommercialToken? {
        val user = auth.currentUser ?: return null
        return try {
            val result = user.getIdToken(forceRefresh).await()
            CommercialToken(
                signInProvider = result.signInProvider,
                email = result.claims["email"] as? String,
                emailVerified = result.claims["email_verified"] as? Boolean,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw CommercialSourceException(failureFor(e), e)
        }
    }
}

private class FirestoreCommercialGrantSource : CommercialGrantSource {
    private val firestore = FirebaseFirestore.getInstance()

    override suspend fun grant(uid: String): CommercialGrant {
        return try {
            val document = firestore
                .collection("entitlements")
                .document(uid)
                .get(Source.SERVER)
                .await()

            CommercialGrant(
                exists = document.exists(),
                active = document.getBoolean("active") == true,
                expiresAt = document.getTimestamp("expiresAt")?.toDate()?.time,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw CommercialSourceException(failureFor(e), e)
        }
    }
}

private fun failureFor(error: Throwable): CommercialFailure = when (error) {
    is FirebaseNetworkException -> CommercialFailure.NETWORK
    is FirebaseFirestoreException -> when (error.code) {
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> CommercialFailure.QUOTA
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> CommercialFailure.PERMISSION
        FirebaseFirestoreException.Code.UNAUTHENTICATED -> CommercialFailure.UNAUTHENTICATED
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
        FirebaseFirestoreException.Code.ABORTED,
        FirebaseFirestoreException.Code.INTERNAL,
        FirebaseFirestoreException.Code.UNKNOWN -> CommercialFailure.SERVER
        else -> CommercialFailure.UNKNOWN
    }
    else -> CommercialFailure.UNKNOWN
}

internal class CommercialAccessService(
    context: Context,
    private val auth: CommercialAuth = FirebaseCommercialAuth(),
    private val grants: CommercialGrantSource = FirestoreCommercialGrantSource(),
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    private val mutex = Mutex()

    companion object {
        internal const val PREFERENCES = "commercial_license"

        internal const val NORMAL_REVALIDATION_MILLIS = 24L * 60 * 60 * 1000
        internal const val MIN_AUTOMATIC_INTERVAL_MILLIS = 6L * 60 * 60 * 1000
        internal const val OFFLINE_GRACE_MILLIS = 7L * 24 * 60 * 60 * 1000

        private const val KEY_UID = "uid"
        private const val KEY_VALIDATED_AT = "validatedAt"
        private const val KEY_VALID_UNTIL = "validUntil"
        private const val KEY_LAST_ATTEMPT_AT = "lastAttemptAt"
        private const val KEY_LAST_RESULT_UID = "lastResultUid"
        private const val KEY_LAST_RESULT = "lastResult"
        private const val KEY_HAD_GRANT_UID = "hadGrantUid"

        private const val ADMIN_EMAIL = "valdenor.tavares@gmail.com"
        private const val TAG = "CommercialAccess"
    }

    suspend fun verify(force: Boolean = false): CommercialAccess = mutex.withLock {
        verifyLocked(force)
    }

    private suspend fun verifyLocked(force: Boolean): CommercialAccess {
        val now = clock()
        val user = auth.currentUser()

        if (user == null) {
            clearSession()
            return CommercialAccess.LOGIN_REQUIRED
        }

        if (!user.emailVerified) {
            clearSession()
            return CommercialAccess.LOGIN_REQUIRED
        }

        val cachedAuthorized = cachedAuthorized(user.uid, now)

        if (!force) {
            automaticCachedResult(user.uid, now, cachedAuthorized)?.let {
                return it
            }
        }

        markAttempt(user.uid, now)

        return try {
            val token = auth.token(false)
                ?: return finish(user.uid, CommercialAccess.SESSION_INVALID)

            val current = auth.currentUser()
            if (current == null) {
                clearSession()
                return CommercialAccess.LOGIN_REQUIRED
            }
            if (current.uid != user.uid) {
                return finish(user.uid, CommercialAccess.SESSION_INVALID)
            }

            if (token.signInProvider != "google.com") {
                clearSession()
                return finish(user.uid, CommercialAccess.SESSION_INVALID)
            }

            if (token.email == ADMIN_EMAIL && token.emailVerified == true) {
                return authorize(user.uid, null, now)
            }

            val grant = grants.grant(user.uid)

            if (auth.currentUser()?.uid != user.uid) {
                return finish(user.uid, CommercialAccess.SESSION_INVALID)
            }

            evaluateGrant(user.uid, grant, now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFailure(user.uid, e, cachedAuthorized, now)
        }
    }

    private fun automaticCachedResult(
        uid: String,
        now: Long,
        cachedAuthorized: Boolean,
    ): CommercialAccess? {
        val validatedAt = if (prefs.getString(KEY_UID, null) == uid) {
            prefs.getLong(KEY_VALIDATED_AT, 0L)
        } else {
            0L
        }

        val lastAttemptAt = if (prefs.getString(KEY_LAST_RESULT_UID, null) == uid) {
            prefs.getLong(KEY_LAST_ATTEMPT_AT, 0L)
        } else {
            0L
        }

        if (cachedAuthorized &&
            now >= validatedAt &&
            now - validatedAt < NORMAL_REVALIDATION_MILLIS) {
            return CommercialAccess.AUTHORIZED
        }

        val recentAttempt = lastAttemptAt != 0L &&
            now >= lastAttemptAt &&
            now - lastAttemptAt < MIN_AUTOMATIC_INTERVAL_MILLIS

        if (cachedAuthorized && recentAttempt) {
            return CommercialAccess.AUTHORIZED
        }

        if (!cachedAuthorized && recentAttempt) {
            lastResult(uid)?.takeIf { it != CommercialAccess.AUTHORIZED }?.let {
                return it
            }
        }

        return null
    }

    private fun cachedAuthorized(uid: String, now: Long): Boolean =
        prefs.getString(KEY_UID, null) == uid &&
            now >= prefs.getLong(KEY_VALIDATED_AT, Long.MAX_VALUE) &&
            now < prefs.getLong(KEY_VALID_UNTIL, 0L)

    private fun authorize(
        uid: String,
        expiresAt: Long?,
        now: Long,
    ): CommercialAccess {
        val deadline = minOf(
            now + OFFLINE_GRACE_MILLIS,
            expiresAt ?: Long.MAX_VALUE,
        )

        prefs.edit()
            .putString(KEY_UID, uid)
            .putLong(KEY_VALIDATED_AT, now)
            .putLong(KEY_VALID_UNTIL, deadline)
            .putString(KEY_HAD_GRANT_UID, uid)
            .putString(KEY_LAST_RESULT_UID, uid)
            .putString(KEY_LAST_RESULT, CommercialAccess.AUTHORIZED.name)
            .commit()

        return CommercialAccess.AUTHORIZED
    }

    private fun evaluateGrant(
        uid: String,
        grant: CommercialGrant,
        now: Long,
    ): CommercialAccess {
        if (!grant.exists) {
            val hadGrant = prefs.getString(KEY_HAD_GRANT_UID, null) == uid
            clearValidatedLicense()
            return finish(
                uid,
                if (hadGrant) CommercialAccess.LICENSE_REVOKED
                else CommercialAccess.PAYMENT_REQUIRED,
            )
        }

        val active = grant.active
        val expired = grant.expiresAt?.let { it <= now } == true

        if (!active || expired) {
            clearValidatedLicense()
            return finish(uid, CommercialAccess.LICENSE_REVOKED)
        }

        return authorize(uid, grant.expiresAt, now)
    }

    private fun handleFailure(
        uid: String,
        error: Exception,
        cachedAuthorized: Boolean,
        now: Long,
    ): CommercialAccess {
        val failure = (error as? CommercialSourceException)?.failure
            ?: CommercialFailure.UNKNOWN

        Log.w(
            TAG,
            "Falha ao validar licença (uid=$uid, failure=$failure). " +
                "A licença local será preservada quando válida.",
            error,
        )

        val result = when (failure) {
            CommercialFailure.NETWORK -> {
                if (cachedAuthorized) CommercialAccess.AUTHORIZED
                else CommercialAccess.OFFLINE
            }
            CommercialFailure.QUOTA,
            CommercialFailure.SERVER,
            CommercialFailure.UNKNOWN -> {
                if (cachedAuthorized) CommercialAccess.AUTHORIZED
                else CommercialAccess.SERVER_UNAVAILABLE
            }
            CommercialFailure.PERMISSION -> {
                Log.w(
                    TAG,
                    "PERMISSION_DENIED não é tratado como revogação comercial.",
                )
                if (cachedAuthorized) CommercialAccess.AUTHORIZED
                else CommercialAccess.PERMISSION_ERROR
            }
            CommercialFailure.UNAUTHENTICATED -> {
                Log.w(
                    TAG,
                    "UNAUTHENTICATED não é tratado como revogação comercial.",
                )
                if (cachedAuthorized) CommercialAccess.AUTHORIZED
                else CommercialAccess.SESSION_INVALID
            }
        }

        return finish(uid, result, now)
    }

    private fun markAttempt(uid: String, now: Long) {
        prefs.edit()
            .putString(KEY_LAST_RESULT_UID, uid)
            .putLong(KEY_LAST_ATTEMPT_AT, now)
            .commit()
    }

    private fun finish(uid: String, result: CommercialAccess, now: Long = clock()): CommercialAccess {
        prefs.edit()
            .putString(KEY_LAST_RESULT_UID, uid)
            .putString(KEY_LAST_RESULT, result.name)
            .putLong(KEY_LAST_ATTEMPT_AT, now)
            .commit()
        return result
    }

    private fun lastResult(uid: String): CommercialAccess? {
        if (prefs.getString(KEY_LAST_RESULT_UID, null) != uid) return null
        val name = prefs.getString(KEY_LAST_RESULT, null) ?: return null
        return runCatching { CommercialAccess.valueOf(name) }.getOrNull()
    }

    private fun clearValidatedLicense() {
        prefs.edit()
            .remove(KEY_UID)
            .remove(KEY_VALIDATED_AT)
            .remove(KEY_VALID_UNTIL)
            .commit()
    }

    private fun clearSession() {
        prefs.edit().clear().commit()
    }
}
