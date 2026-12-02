package com.inssaprova.app

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

internal enum class CommercialAccess {
    AUTHORIZED,
    PAYMENT_REQUIRED,
    LOGIN_REQUIRED,
    UNAVAILABLE
}

internal class CommercialAccessService(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("commercial_license", Context.MODE_PRIVATE)

    private val offlinePeriod = 7L * 24 * 60 * 60 * 1000

    private fun authorize(
        uid: String,
        expiresAt: Long? = null
    ): CommercialAccess {
        val now = System.currentTimeMillis()
        val deadline = minOf(
            now + offlinePeriod,
            expiresAt ?: Long.MAX_VALUE
        )

        prefs.edit()
            .putString("uid", uid)
            .putLong("validatedAt", now)
            .putLong("validUntil", deadline)
            .apply()

        return CommercialAccess.AUTHORIZED
    }

    private fun revoke() {
        prefs.edit().clear().apply()
    }

    private fun offline(uid: String): CommercialAccess {
        val now = System.currentTimeMillis()
        val valid = prefs.getString("uid", null) == uid &&
            now >= prefs.getLong("validatedAt", Long.MAX_VALUE) &&
            now < prefs.getLong("validUntil", 0)

        return if (valid) CommercialAccess.AUTHORIZED
        else CommercialAccess.UNAVAILABLE
    }


    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()

    suspend fun verify(): CommercialAccess {
        val user = auth.currentUser ?: run {
            revoke()
            return CommercialAccess.LOGIN_REQUIRED
        }

        if (!user.isEmailVerified) {
            revoke()
            return CommercialAccess.LOGIN_REQUIRED
        }

        return try {
            val token = user.getIdToken(true).await()

            if (auth.currentUser?.uid != user.uid ||
                token.signInProvider != "google.com") {
                revoke()
                return CommercialAccess.LOGIN_REQUIRED
            }

            if (token.claims["email"] ==
                "valdenor.tavares@gmail.com" &&
                token.claims["email_verified"] == true) {
                return authorize(user.uid)
            }

            val grant = firestore
                .collection("entitlements")
                .document(user.uid)
                .get(Source.SERVER)
                .await()

            if (auth.currentUser?.uid != user.uid) {
                return CommercialAccess.LOGIN_REQUIRED
            }

            val active = grant.getBoolean("active") == true
            val expiresAt = grant.getTimestamp("expiresAt")

            val valid = grant.exists() &&
                active &&
                grant.contains("expiresAt") &&
                (grant.get("expiresAt") == null ||
                    (expiresAt != null &&
                     expiresAt.toDate().time >
                     System.currentTimeMillis()))

            if (valid) {
                authorize(user.uid, expiresAt?.toDate()?.time)
            } else {
                revoke()
                CommercialAccess.PAYMENT_REQUIRED
            }

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (auth.currentUser?.uid != user.uid) {
                CommercialAccess.LOGIN_REQUIRED
            } else if (
                e is FirebaseNetworkException ||
                (e is FirebaseFirestoreException &&
                    e.code in listOf(
                        FirebaseFirestoreException.Code.UNAVAILABLE,
                        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
                    ))
            ) {
                offline(user.uid)
            } else {
                revoke()
                CommercialAccess.UNAVAILABLE
            }
        }
    }
}
