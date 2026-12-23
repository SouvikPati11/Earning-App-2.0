package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.isRetryableFirestoreError
import com.google.firebase.firestore.FirebaseFirestoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("BCP Reward", appName)
    }

    @Test
    fun isRetryableFirestoreError_matchesOnlyTransientNetworkCodes() {
        val unavailable = FirebaseFirestoreException(
            "Client is offline",
            FirebaseFirestoreException.Code.UNAVAILABLE
        )
        val deadline = FirebaseFirestoreException(
            "Timed out",
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
        )
        val denied = FirebaseFirestoreException(
            "Permission denied",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        assertTrue(isRetryableFirestoreError(RuntimeException(unavailable)))
        assertTrue(isRetryableFirestoreError(deadline))
        assertFalse(isRetryableFirestoreError(denied))
        assertFalse(isRetryableFirestoreError(IllegalStateException("offline")))
    }
}
