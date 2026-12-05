package com.inssaprova.app

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class CommercialAccessServiceTest {

    private lateinit var context: Context
    private lateinit var auth: FakeCommercialAuth
    private lateinit var grants: FakeCommercialGrantSource
    private var now = 1_700_000_000_000L

    private val prefs
        get() = context.getSharedPreferences(
            CommercialAccessService.PREFERENCES,
            Context.MODE_PRIVATE,
        )

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        prefs.edit().clear().commit()
        auth = FakeCommercialAuth()
        grants = FakeCommercialGrantSource()
        now = 1_700_000_000_000L
    }

    private fun service() = CommercialAccessService(
        context = context,
        auth = auth,
        grants = grants,
        clock = { now },
    )

    @Test
    fun activeGrantAuthorizesAndUsesNonForcedToken() = runBlocking {
        val result = service().verify()

        assertEquals(CommercialAccess.AUTHORIZED, result)
        assertEquals(1, grants.reads)
        assertEquals(listOf(false), auth.tokenCalls)
        assertEquals("user-1", prefs.getString("uid", null))
        assertTrue(prefs.getLong("validUntil", 0L) > now)
    }

    @Test
    fun doesNotReadAgainWithinTwentyFourHours() = runBlocking {
        val service = service()

        assertEquals(CommercialAccess.AUTHORIZED, service.verify())
        now += 23L * 60 * 60 * 1000
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())

        assertEquals(1, grants.reads)
        assertEquals(1, auth.tokenCalls.size)
    }

    @Test
    fun revalidatesAfterTwentyFourHours() = runBlocking {
        val service = service()

        assertEquals(CommercialAccess.AUTHORIZED, service.verify())
        now += 25L * 60 * 60 * 1000
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())

        assertEquals(2, grants.reads)
        assertEquals(listOf(false, false), auth.tokenCalls)
    }

    @Test
    fun automaticAttemptsRespectSixHourMinimumAfterFailure() = runBlocking {
        grants.failure = CommercialSourceException(CommercialFailure.QUOTA)
        val service = service()

        assertEquals(CommercialAccess.SERVER_UNAVAILABLE, service.verify())
        now += 60L * 60 * 1000
        assertEquals(CommercialAccess.SERVER_UNAVAILABLE, service.verify())

        assertEquals(1, grants.reads)

        now += 5L * 60 * 60 * 1000
        assertEquals(CommercialAccess.SERVER_UNAVAILABLE, service.verify())
        assertEquals(2, grants.reads)
    }

    @Test
    fun validLocalLicenseSurvivesNetworkFailure() = runBlocking {
        val service = service()
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())

        grants.failure = CommercialSourceException(CommercialFailure.NETWORK)
        now += 25L * 60 * 60 * 1000

        assertEquals(CommercialAccess.AUTHORIZED, service.verify())
        assertEquals("user-1", prefs.getString("uid", null))
    }

    @Test
    fun validLocalLicenseSurvivesQuotaExhaustion() = runBlocking {
        val service = service()
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())

        grants.failure = CommercialSourceException(CommercialFailure.QUOTA)
        now += 25L * 60 * 60 * 1000

        assertEquals(CommercialAccess.AUTHORIZED, service.verify())
        assertTrue(prefs.getLong("validUntil", 0L) > now)
    }

    @Test
    fun offlineWithoutValidCacheReportsOfflineAndExpiresAfterSevenDays() = runBlocking {
        val service = service()
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())

        grants.failure = CommercialSourceException(CommercialFailure.NETWORK)
        now += 6L * 24 * 60 * 60 * 1000
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())

        now += 2L * 24 * 60 * 60 * 1000
        assertEquals(CommercialAccess.OFFLINE, service.verify())
    }

    @Test
    fun revokedGrantRemovesLocalAuthorization() = runBlocking {
        val service = service()
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())

        grants.grant = CommercialGrant(exists = true, active = false, expiresAt = null)
        now += 25L * 60 * 60 * 1000

        assertEquals(CommercialAccess.LICENSE_REVOKED, service.verify())
        assertNull(prefs.getString("uid", null))
        assertFalse(prefs.contains("validUntil"))
    }

    @Test
    fun expiredGrantIsRevoked() = runBlocking {
        grants.grant = CommercialGrant(
            exists = true,
            active = true,
            expiresAt = now - 1L,
        )

        assertEquals(CommercialAccess.LICENSE_REVOKED, service().verify())
        assertNull(prefs.getString("uid", null))
    }

    @Test
    fun missingGrantWithoutHistoryRequestsPayment() = runBlocking {
        grants.grant = CommercialGrant(exists = false, active = false, expiresAt = null)

        assertEquals(CommercialAccess.PAYMENT_REQUIRED, service().verify())
        assertNull(prefs.getString("uid", null))
    }

    @Test
    fun missingGrantAfterPriorAuthorizationIsReportedAsRevoked() = runBlocking {
        val service = service()
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())

        grants.grant = CommercialGrant(exists = false, active = false, expiresAt = null)
        now += 25L * 60 * 60 * 1000

        assertEquals(CommercialAccess.LICENSE_REVOKED, service.verify())
    }

    @Test
    fun switchingAccountChecksImmediatelyAndDoesNotReusePreviousUid() = runBlocking {
        val service = service()
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())
        assertEquals("user-1", prefs.getString("uid", null))

        auth.user = CommercialUser("user-2", emailVerified = true)
        auth.token = CommercialToken("google.com", "second@example.com", true)
        grants.grant = CommercialGrant(exists = true, active = false, expiresAt = null)
        now += 60L * 60 * 1000

        assertEquals(CommercialAccess.LICENSE_REVOKED, service.verify())
        assertNull(prefs.getString("uid", null))
        assertEquals(2, grants.reads)
    }

    @Test
    fun switchingToAnotherAccountCannotUsePreviousOfflineCache() = runBlocking {
        val service = service()
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())

        auth.user = CommercialUser("user-2", emailVerified = true)
        auth.token = CommercialToken("google.com", "second@example.com", true)
        grants.failure = CommercialSourceException(CommercialFailure.NETWORK)
        now += 60L * 60 * 1000

        assertEquals(CommercialAccess.OFFLINE, service.verify())
        assertFalse(prefs.getString("uid", null) == "user-2")
        assertEquals("user-1", prefs.getString("uid", null))
    }

    @Test
    fun signedOutUserRequiresLogin() = runBlocking {
        auth.user = null

        assertEquals(CommercialAccess.LOGIN_REQUIRED, service().verify())
        assertNull(prefs.getString("uid", null))
        assertTrue(auth.tokenCalls.isEmpty())
    }

    @Test
    fun unverifiedUserRequiresLogin() = runBlocking {
        auth.user = CommercialUser("user-1", emailVerified = false)

        assertEquals(CommercialAccess.LOGIN_REQUIRED, service().verify())
        assertTrue(auth.tokenCalls.isEmpty())
    }

    @Test
    fun nonGoogleProviderIsAnInvalidSessionWithoutCommercialRevocation() = runBlocking {
        auth.token = CommercialToken("password", "user@example.com", true)

        assertEquals(CommercialAccess.SESSION_INVALID, service().verify())
        assertEquals(0, grants.reads)
    }

    @Test
    fun nullTokenIsAnInvalidSession() = runBlocking {
        auth.token = null

        assertEquals(CommercialAccess.SESSION_INVALID, service().verify())
    }

    @Test
    fun accountChangeDuringGrantIsNotAuthorized() = runBlocking {
        grants.onRead = {
            auth.user = CommercialUser("user-2", emailVerified = true)
        }

        assertEquals(CommercialAccess.SESSION_INVALID, service().verify())
        assertNull(prefs.getString("uid", null))
    }

    @Test
    fun permissionDeniedDoesNotRevokeValidLocalLicense() = runBlocking {
        val service = service()
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())

        grants.failure = CommercialSourceException(CommercialFailure.PERMISSION)
        now += 25L * 60 * 60 * 1000

        assertEquals(CommercialAccess.AUTHORIZED, service.verify())
        assertEquals("user-1", prefs.getString("uid", null))
    }

    @Test
    fun permissionDeniedWithoutCacheIsNotPaymentRequiredOrRevoked() = runBlocking {
        grants.failure = CommercialSourceException(CommercialFailure.PERMISSION)

        val result = service().verify()

        assertEquals(CommercialAccess.PERMISSION_ERROR, result)
        assertFalse(result == CommercialAccess.PAYMENT_REQUIRED)
        assertFalse(result == CommercialAccess.LICENSE_REVOKED)
    }

    @Test
    fun unauthenticatedWithoutCacheIsSessionInvalid() = runBlocking {
        grants.failure = CommercialSourceException(CommercialFailure.UNAUTHENTICATED)

        val result = service().verify()

        assertEquals(CommercialAccess.SESSION_INVALID, result)
        assertFalse(result == CommercialAccess.PAYMENT_REQUIRED)
        assertFalse(result == CommercialAccess.LICENSE_REVOKED)
    }

    @Test
    fun manualVerificationBypassesMinimumInterval() = runBlocking {
        val service = service()
        assertEquals(CommercialAccess.AUTHORIZED, service.verify())

        now += 60L * 60 * 1000
        assertEquals(CommercialAccess.AUTHORIZED, service.verify(force = true))

        assertEquals(2, grants.reads)
        assertEquals(listOf(false, false), auth.tokenCalls)
    }

    private class FakeCommercialAuth : CommercialAuth {
        var user: CommercialUser? = CommercialUser("user-1", emailVerified = true)
        var token: CommercialToken? = CommercialToken("google.com", "user@example.com", true)
        var tokenFailure: Exception? = null
        val tokenCalls = mutableListOf<Boolean>()

        override fun currentUser(): CommercialUser? = user

        override suspend fun token(forceRefresh: Boolean): CommercialToken? {
            tokenCalls += forceRefresh
            tokenFailure?.let { throw it }
            return token
        }
    }

    private class FakeCommercialGrantSource : CommercialGrantSource {
        var grant = CommercialGrant(exists = true, active = true, expiresAt = null)
        var failure: Exception? = null
        var onRead: (() -> Unit)? = null
        var reads = 0

        override suspend fun grant(uid: String): CommercialGrant {
            reads++
            onRead?.invoke()
            failure?.let { throw it }
            return grant
        }
    }
}
