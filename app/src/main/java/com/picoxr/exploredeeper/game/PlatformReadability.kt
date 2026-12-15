package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3

data class PlatformMarkPose(val position: MotionVector3, val size: MotionVector3, val yaw: Float)

object PlatformReadability {
    private const val TREAD = .50f
    private val poses = PlatformKind.entries.associateWith { buildMarks(it) }

    fun marks(kind: PlatformKind): List<PlatformMarkPose> = poses.getValue(kind)

    private fun buildMarks(kind: PlatformKind): List<PlatformMarkPose> = when (kind) {
        PlatformKind.NORMAL -> listOf(
            PlatformMarkPose(MotionVector3(-.31f, TREAD, .33f), MotionVector3(.16f, .025f, .035f), -12f),
            PlatformMarkPose(MotionVector3(.31f, TREAD, -.33f), MotionVector3(.16f, .025f, .035f), -12f),
        )
        PlatformKind.MOVING -> listOf(
            PlatformMarkPose(MotionVector3(-.12f, TREAD, 0f), MotionVector3(.26f, .025f, .035f), 32f),
            PlatformMarkPose(MotionVector3(.12f, TREAD, 0f), MotionVector3(.26f, .025f, .035f), -32f),
        )
        PlatformKind.CRUMBLING -> listOf(
            PlatformMarkPose(MotionVector3(-.18f, TREAD, .08f), MotionVector3(.34f, .025f, .032f), 37f),
            PlatformMarkPose(MotionVector3(.12f, TREAD, -.12f), MotionVector3(.28f, .025f, .032f), -24f),
            PlatformMarkPose(MotionVector3(.25f, TREAD, .18f), MotionVector3(.16f, .025f, .03f), 58f),
        )
        PlatformKind.BOUNCE -> listOf(
            PlatformMarkPose(MotionVector3(0f, TREAD, 0f), MotionVector3(.34f, .025f, .045f), 45f),
            PlatformMarkPose(MotionVector3(0f, TREAD, 0f), MotionVector3(.34f, .025f, .045f), -45f),
        )
    }
}
