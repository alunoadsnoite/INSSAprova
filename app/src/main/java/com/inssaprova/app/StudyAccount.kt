package com.inssaprova.app

import android.content.Context
import com.google.firebase.auth.FirebaseAuth

internal object StudyAccount {

    private fun prefs(context: Context) =
        context.getSharedPreferences(
            "study_account_binding",
            Context.MODE_PRIVATE
        )

    fun linkedUid(context: Context): String? =
        prefs(context).getString("linked_uid", null)

    fun linkedEmail(context: Context): String? =
        prefs(context).getString("linked_email", null)

    @Synchronized
    fun linkCurrentAccount(context: Context): Boolean {
        val user = FirebaseAuth.getInstance().currentUser
            ?: return false

        if (!user.isEmailVerified) return false

        val previous = linkedUid(context)

        if (previous != null) {
            return previous == user.uid
        }

        return prefs(context).edit()
            .putString("linked_uid", user.uid)
            .putString("linked_email", user.email)
            .commit()
    }

    fun canSynchronize(context: Context): Boolean {
        val user = FirebaseAuth.getInstance().currentUser
            ?: return false

        return user.isEmailVerified &&
            linkedUid(context) == user.uid
    }

    fun accountMismatch(context: Context): Boolean {
        val linked = linkedUid(context) ?: return false
        val current = FirebaseAuth.getInstance().currentUser
            ?: return false

        return linked != current.uid
    }
}
