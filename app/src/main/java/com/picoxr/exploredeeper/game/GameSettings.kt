package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.TurnMode

enum class JumpInputMode { BUTTON, LIGHT_JUMP }
enum class PlayPosture { STANDING, SEATED }
enum class ComfortTurn { SNAP_30, SNAP_45, SMOOTH }
enum class QualityLevel { PERFORMANCE, BALANCED, QUALITY }
enum class CameraMode { FIRST_PERSON, THIRD_PERSON }

/**
 * Which tracking source drives movement/actions. AUTO prefers controller when
 * its data is present and otherwise falls back to eye + hand tracking, which is
 * essential on headsets used without paired controllers.
 */
enum class ControlScheme { AUTO, CONTROLLER, HANDS_FREE }

data class GameSettings(
    val jumpInputMode: JumpInputMode = JumpInputMode.BUTTON,
    val posture: PlayPosture = PlayPosture.STANDING,
    val comfortTurn: ComfortTurn = ComfortTurn.SNAP_30,
    val reducedFallSpeed: Boolean = false,
    val vignetteEnabled: Boolean = true,
    val reducedFlashes: Boolean = false,
    val qualityLevel: QualityLevel = QualityLevel.BALANCED,
    val cameraMode: CameraMode = CameraMode.FIRST_PERSON,
    val diveSkill: DiveSkill = DiveSkill.ROCKET_DIVE,
    val controlScheme: ControlScheme = ControlScheme.AUTO,
) {
    fun toRunConfig(): FallingRunConfig = FallingRunConfig(
        diveSkill = diveSkill,
        diveSpeed = if (reducedFallSpeed) 8f else 12f,
        maximumFallSpeed = if (reducedFallSpeed) 5.8f else 8f,
        gravity = if (reducedFallSpeed) 5.8f else 7.5f,
        eyeHeightMeters = if (posture == PlayPosture.SEATED) 1.2f else 1.65f,
        turnMode = when (comfortTurn) {
            ComfortTurn.SNAP_30 -> TurnMode.Snap(30f)
            ComfortTurn.SNAP_45 -> TurnMode.Snap(45f)
            ComfortTurn.SMOOTH -> TurnMode.Smooth(80f)
        },
    )
}
