package com.picoxr.exploredeeper.platform

import android.os.Bundle
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

class LaunchActivity : SpatialLaunchActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestTrackingPermissionsIfNeeded()
    }

    /**
     * Eye/hand tracking are PICO dangerous runtime permissions. Request them up
     * front so the tracking providers can start with consent. Missing grants are
     * non-fatal: the input layer falls back to controllers / injected frames.
     */
    private fun requestTrackingPermissionsIfNeeded() {
        val needed = TRACKING_PERMISSIONS.filter {
            ContextCompat.checkSelfPermission(this, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) {
            runCatching {
                ActivityCompat.requestPermissions(this, needed.toTypedArray(), REQUEST_TRACKING)
            }
        }
    }

    private companion object {
        const val REQUEST_TRACKING = 0x5EED
        val TRACKING_PERMISSIONS = arrayOf(
            "com.picovr.permission.EYE_TRACKING",
            "com.picovr.permission.HAND_TRACKING",
        )
    }
}
