package com.inssaprova.app

import com.google.firebase.auth.FirebaseAuth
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

internal class CommercialAccessService {

    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()

    suspend fun verify(): CommercialAccess {
        val user = auth.currentUser
            ?: return CommercialAccess.LOGIN_REQUIRED

        if (!user.isEmailVerified) {
            return CommercialAccess.LOGIN_REQUIRED
        }

        return try {
            val token = user.getIdToken(true).await()

            if (auth.currentUser?.uid != user.uid ||
                token.signInProvider != "google.com") {
                return CommercialAccess.LOGIN_REQUIRED
            }

            if (token.claims["email"] ==
                "valdenor.tavares@gmail.com" &&
                token.claims["email_verified"] == true) {
                return CommercialAccess.AUTHORIZED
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
                CommercialAccess.AUTHORIZED
            } else {
                CommercialAccess.PAYMENT_REQUIRED
            }

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CommercialAccess.UNAVAILABLE
        }
    }
}
