package com.picoxr.exploredeeper.content

import android.content.Context
import android.graphics.BitmapFactory
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.picoxr.exploredeeper.game.CaveTheme
import com.picoxr.exploredeeper.game.HazardKind
import com.picoxr.exploredeeper.game.PickupKind
import com.picoxr.exploredeeper.game.PlatformKind
import com.picoxr.exploredeeper.game.CameraMode
import com.picoxr.exploredeeper.game.RunHazard
import com.picoxr.exploredeeper.game.RunPickup
import com.picoxr.exploredeeper.game.RunPlatform
import com.picoxr.exploredeeper.game.ExpeditionLandmark
import com.picoxr.exploredeeper.game.ShaftBoundary
import kotlin.math.cos
import kotlin.math.sin

/** Code-owned fallback scene used while the managed Spatial Editor is unavailable. */
class ExploreDeeperSceneFactory(context: Context) {
    private val box = MeshResource.createBox(Vector3(1f), 0.04f)
    private val sharpBox = MeshResource.createBox(Vector3(1f), 0f)
    private val sphere = MeshResource.createSphere(0.5f)
    private val cylinder = MeshResource.createCylinder(0.5f, 1f)
    private val cone = MeshResource.createCone(0.5f, 1f)
    private val torus = MeshResource.createTorus(0.5f, 0.36f)
    private val guardianOrbit = MeshResource.createTorus(.66f, .651f)
    private val pickupModels = mutableMapOf<PickupKind, Entity>()
    private var spikeModel: Entity? = null
    private var infrastructureKit: Entity? = null

    // Ambient lights — created once in createEnvironment(), mutated per-frame
    // by DepthEnvironmentVisuals.update() for theme transitions + damage pulse.
    var caveFillLight: Entity? = null
    var caveRearFillLight: Entity? = null
    var entranceWarmLight: Entity? = null
    var abyssColdBounce: Entity? = null

    private val rock = pbrMaterial(context, "rock/Rock064_1K-JPG", roughness = 0.9f, metallic = 0.02f)
    // Keep all visible stone surfaces on the real PBR material. Earlier unlit
    // "dark/light" stand-ins became flat blue-grey cards in the emulator.
    private val rockDark = rock
    private val rockLight = rock
    private val rockEdge = material(0.32f, 0.82f, 0.64f)
    private val wood = pbrMaterial(context, "wood/Wood062_1K-JPG", roughness = 0.82f, metallic = 0.02f)
    private val woodLight = wood
    private val metal = pbrMaterial(context, "metal/Metal032_1K-JPG", roughness = 0.72f, metallic = 0.72f)
    private val rust = metal
    private val danger = material(1f, 0.18f, 0.08f)
    private val warning = material(1f, 0.58f, 0.08f)
    private val ice = material(0.42f, 0.82f, 1f)
    private val frost = material(0.78f, 0.94f, 1f)
    private val rune = material(0.12f, 0.72f, 1f)
    private val shield = material(0.22f, 0.86f, 0.62f)
    private val time = material(0.66f, 0.42f, 1f)
    private val dash = material(0.12f, 0.72f, 1f)
    private val rocketPlume = UnlitMaterial.create(BlendingMode.FADE).apply {
        setBaseColor(Color4(.30f, .57f, .69f, 1f))
        setOpacity(.24f)
        setDepthWrite(false)
        setDepthTest(true)
    }
    private val rocketCore = UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(Color4(.76f, .89f, 1f, 1f))
        setOpacity(.58f)
        setDepthWrite(false)
        setDepthTest(true)
    }
    private val guardianSurface = UnlitMaterial.create(BlendingMode.FADE).apply {
        setBaseColor(Color4(.29f, .62f, .73f, 1f))
        setOpacity(.09f)
        setDepthWrite(false)
        setDepthTest(true)
    }
    private val guardianEdge = UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(Color4(.44f, .78f, .87f, 1f))
        setOpacity(.32f)
        setDepthWrite(false)
        setDepthTest(true)
    }
    private val flameCore = UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(Color4(1f, .76f, .43f, 1f))
        setOpacity(.48f)
        setDepthWrite(false)
        setDepthTest(true)
    }
    private val glacialCrystal = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4(.61f, .74f, .79f, 1f))
        setRoughness(.28f)
        setMetallic(.02f)
    }
    private val abyss = material(0.008f, 0.012f, 0.025f)
    private val sky = material(0.025f, 0.055f, 0.075f)
    /** Life heart: saturated rose body with a small additive core so it reads in dark bands. */
    private val heartBody = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4(.86f, .10f, .24f, 1f))
        setRoughness(.34f)
        setMetallic(.04f)
    }
    private val heartShine = UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(Color4(1f, .42f, .52f, 1f))
        setOpacity(.42f)
        setDepthWrite(false)
        setDepthTest(true)
    }

    // Seasonal Christmas grotto.  Small saturated accents are reserved for
    // presents and glow bulbs; the snow/pine bodies stay low-saturation so the
    // scene still reads as a cold underground cave rather than a toy box.
    private val festiveSnow = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4(.88f, .94f, .98f, 1f))
        setRoughness(.58f)
        setMetallic(0f)
    }
    private val festivePine = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4(.075f, .30f, .185f, 1f))
        setRoughness(.82f)
        setMetallic(0f)
    }
    private val festiveRed = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4(.55f, .035f, .055f, 1f))
        setRoughness(.52f)
        setMetallic(.02f)
    }
    private val festiveGold = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4(.95f, .66f, .22f, 1f))
        setRoughness(.3f)
        setMetallic(.68f)
    }
    private val festiveWarm = UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(Color4(1f, .75f, .36f, 1f))
        setOpacity(.92f)
        setDepthWrite(false)
        setDepthTest(true)
    }
    private val festiveIce = UnlitMaterial.create(BlendingMode.FADE).apply {
        setBaseColor(Color4(.56f, .82f, 1f, 1f))
        setOpacity(.86f)
        setDepthWrite(false)
        setDepthTest(true)
    }
    private val festiveRedGlow = UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(Color4(1f, .20f, .16f, 1f))
        setOpacity(.90f)
        setDepthWrite(false)
        setDepthTest(true)
    }
    private val festiveGoldGlow = UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(Color4(1f, .74f, .30f, 1f))
        setOpacity(.88f)
        setDepthWrite(false)
        setDepthTest(true)
    }
    private val festivePineGlow = UnlitMaterial.create(BlendingMode.FADE).apply {
        setBaseColor(Color4(.10f, .55f, .30f, 1f))
        setOpacity(.96f)
        setDepthWrite(false)
        setDepthTest(true)
    }

    fun createEnvironment(): Entity = Entity().apply {
        setName("ExploreDeeperEnvironment")
        caveFillLight = Entity().apply {
            setName("CaveFillLight")
            components.set(DirectionalLightComponent(Color4(0.48f, 0.66f, 0.76f, 1f), 3100f, false))
            components[TransformComponent::class.java]?.eulerAngles = EulerAngles(-42f, 24f, 0f)
        }
        addChild(caveFillLight!!)
        caveRearFillLight = Entity().apply {
            setName("CaveRearFillLight")
            components.set(DirectionalLightComponent(Color4(.68f, .73f, .78f, 1f), 2200f, false))
            components[TransformComponent::class.java]?.eulerAngles = EulerAngles(-32f, 204f, 0f)
        }
        addChild(caveRearFillLight!!)
        entranceWarmLight = Entity().apply {
            setName("EntranceWarmLight")
            components.set(PointLightComponent(Color4(1f, 0.55f, 0.24f, 1f), 3600f, 9f))
            components[TransformComponent::class.java]?.position = Vector3(ENTRANCE_X - 0.3f, 3.2f, ENTRANCE_Z - 1.05f)
        }
        addChild(entranceWarmLight!!)
        abyssColdBounce = Entity().apply {
            setName("AbyssColdBounce")
            components.set(PointLightComponent(Color4(0.12f, 0.42f, 0.62f, 1f), 1750f, 8.5f))
            components[TransformComponent::class.java]?.position = Vector3(ENTRANCE_X, -2.4f, ENTRANCE_Z)
        }
        addChild(abyssColdBounce!!)
        addChild(Entity.load("asset://models/presence/trailhead_vault.glb").apply {
            setName("ConnectedTrailheadVault")
            components[TransformComponent::class.java]?.position = Vector3(ENTRANCE_X, 0f, ENTRANCE_Z)
        })
    }

    /**
     * Trailhead camp around the well. Props stay outside the walkable chamber radius so
     * free roam never clips through them, while the flat rune ring marks the well mouth.
     */
    internal fun createEntranceCamp(): EntranceCamp {
        val root = Entity().apply {
            setName("TrailheadCamp")
            components[TransformComponent::class.java]?.position = Vector3(ENTRANCE_X, 0f, ENTRANCE_Z)
        }
        val lamps = mutableListOf<PointLightComponent>()
        val markers = mutableListOf<Entity>()
        val flames = mutableListOf<Entity>()
        val hanging = mutableListOf<Entity>()
        val warmLamp = Color4(1f, .63f, .30f, 1f)

        fun piece(name: String, mesh: MeshResource, material: Material,
                  x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float,
                  yaw: Float = 0f, roll: Float = 0f): Entity {
            val entity = ModelEntity(mesh, material).apply {
                setName(name)
                components[TransformComponent::class.java]?.apply {
                    position = Vector3(x, y, z)
                    scaleVector = Vector3(sx, sy, sz)
                    eulerAngles = EulerAngles(0f, yaw, roll)
                }
            }
            root.addChild(entity)
            return entity
        }

        fun lamp(name: String, x: Float, y: Float, z: Float, intensity: Float, range: Float) {
            val light = PointLightComponent(warmLamp, intensity, range)
            root.addChild(Entity().apply {
                setName(name)
                components[TransformComponent::class.java]?.position = Vector3(x, y, z)
                components.set(light)
            })
            lamps += light
        }

        // Two lantern posts frame the walk from the spawn toward the well.
        listOf(3.4f to 1.4f, -3.3f to -1.6f).forEachIndexed { index, (ox, oz) ->
            piece("LanternFoot$index", box, rock, ox, .045f, oz, .30f, .09f, .30f)
            piece("LanternPost$index", cylinder, wood, ox, .72f, oz, .10f, 1.35f, .10f)
            piece("LanternHood$index", cone, metal, ox, 1.52f, oz, .34f, .22f, .34f)
            piece("LanternGlass$index", box, festiveWarm, ox, 1.36f, oz, .16f, .20f, .16f)
            lamp("LanternLight$index", ox, 1.40f, oz, 1250f, 5f)
        }

        // Supply crates and a barrel by the eastern wall.
        piece("CrateLarge", box, wood, 2.9f, .25f, -2.4f, .55f, .50f, .55f, yaw = 8f)
        piece("CrateSmall", box, wood, 3.5f, .20f, -2.05f, .42f, .40f, .42f, yaw = -14f)
        piece("CrateLid", box, wood, 2.86f, .62f, -2.42f, .36f, .34f, .36f, yaw = 22f)
        piece("BarrelBody", cylinder, wood, -3.0f, .38f, 2.5f, .60f, .76f, .60f)
        piece("BarrelBandLow", cylinder, metal, -3.0f, .18f, 2.5f, .64f, .06f, .64f)
        piece("BarrelBandHigh", cylinder, metal, -3.0f, .58f, 2.5f, .64f, .06f, .64f)

        // Abandoned mine track with a parked cart along the northern wall.
        for (rail in listOf(-3.3f, -3.9f)) {
            piece("MineRail$rail", box, metal, -.2f, .035f, rail, 4.0f, .045f, .06f)
        }
        repeat(7) { index ->
            piece("MineSleeper$index", box, wood, -2.0f + index * .6f, .015f, -3.6f, .9f, .05f, .12f)
        }
        piece("MineCartBody", box, rust, 1.2f, .42f, -3.6f, .62f, .36f, .50f)
        piece("MineCartRim", box, metal, 1.2f, .61f, -3.6f, .66f, .05f, .54f)
        for (wheelX in listOf(-.22f, .22f)) {
            for (wheelZ in listOf(-.31f, .31f)) {
                piece("MineCartWheel", cylinder, metal, 1.2f + wheelX, .16f, -3.6f + wheelZ,
                    .28f, .07f, .28f, roll = 90f)
            }
        }

        // Quartz seam glowing out of a broken rock shoulder.
        piece("QuartzShoulder", sphere, rock, -3.6f, .10f, 2.6f, 1.15f, .44f, .95f)
        listOf(
            Triple(-3.95f, .70f, 2.45f) to 12f,
            Triple(-3.35f, .95f, 2.80f) to -18f,
            Triple(-3.75f, .52f, 3.05f) to 26f,
            Triple(-3.25f, .42f, 2.35f) to -6f,
        ).forEachIndexed { index, (spot, yaw) ->
            piece("QuartzSpire$index", cone, if (index % 2 == 0) rune else glacialCrystal,
                spot.first, spot.second, spot.third,
                .26f, .78f + index * .12f, .26f, yaw = yaw, roll = yaw * .35f)
        }

        // Stalagmites and rubble deepen the chamber silhouette.
        listOf(
            Triple(-1.9f, .55f, 4.2f),
            Triple(4.3f, .85f, .8f),
            Triple(.9f, .45f, 4.5f),
        ).forEachIndexed { index, spot ->
            piece("Stalagmite$index", cone, rock, spot.first, spot.second * .5f, spot.third,
                .48f, spot.second, .48f, yaw = index * 37f)
        }
        listOf(
            Triple(4.1f, .16f, -1.5f), Triple(-4.4f, .13f, -.4f), Triple(3.6f, .11f, 1.9f),
            Triple(-2.6f, .10f, 4.4f), Triple(.4f, .14f, -4.6f),
        ).forEachIndexed { index, spot ->
            piece("Rubble$index", sphere, rock, spot.first, spot.second, spot.third,
                .34f, .26f, .30f, yaw = index * 53f)
        }

        // Fire ring: a real warm anchor for the chamber's ambient light.
        repeat(6) { index ->
            val angle = index * Math.PI / 3.0
            piece("FireStone$index", sphere, rock,
                (2.4f + .38f * sin(angle)).toFloat(), .09f, (3.2f + .38f * cos(angle)).toFloat(),
                .22f, .16f, .22f)
        }
        repeat(3) { index ->
            piece("FireLog$index", cylinder, wood, 2.4f, .10f, 3.2f, .13f, .52f, .13f,
                yaw = index * 60f, roll = 90f)
        }
        repeat(3) { index ->
            flames += piece("FireTongue$index", cone, festiveWarm, 2.4f + (index - 1) * .07f, .26f, 3.2f,
                .17f, .30f, .17f, yaw = index * 41f)
        }
        lamp("CampfireLight", 2.4f, .52f, 3.2f, 1500f, 5.5f)

        // Survey tripod left behind by the previous expedition.
        repeat(3) { index ->
            val angle = Math.toRadians(120.0 * index)
            piece("TripodLeg$index", cylinder, wood,
                (2.2f + .17f * sin(angle)).toFloat(), .56f, (3.6f + .17f * cos(angle)).toFloat(),
                .05f, 1.15f, .05f, yaw = index * 120f, roll = 11f)
        }
        piece("TripodHead", box, metal, 2.2f, 1.14f, 3.6f, .22f, .12f, .22f, yaw = 18f)
        piece("RopeCoil", torus, wood, -4.2f, .06f, -1.2f, .34f, .10f, .34f)

        // Two hanging lamps carry the warm register up toward the vault crown.
        listOf(1.6f to 1.1f, -2.0f to -1.35f).forEachIndexed { index, (ox, oz) ->
            val height = if (index == 0) 4.2f else 4.3f
            piece("HangingChain$index", cylinder, metal, ox, height + .28f, oz, .03f, .55f, .03f)
            piece("HangingHood$index", cone, metal, ox, height + .12f, oz, .26f, .16f, .26f)
            hanging += piece("HangingGlass$index", box, festiveWarm, ox, height, oz, .13f, .17f, .13f)
        }

        // Flat rune ring on the floor marks the exact trigger for the countdown.
        val markerRing = 1.55f
        repeat(12) { index ->
            val angle = index * Math.PI / 6.0
            val marker = ModelEntity(box, festiveWarm).apply {
                setName("WellRuneMarker$index")
                components[TransformComponent::class.java]?.apply {
                    position = Vector3((markerRing * sin(angle)).toFloat(), .022f, (markerRing * cos(angle)).toFloat())
                    scaleVector = Vector3(.09f, .03f, .22f)
                    eulerAngles = EulerAngles(0f, Math.toDegrees(angle).toFloat(), 0f)
                }
            }
            root.addChild(marker)
            markers += marker
        }

        return EntranceCamp(root, lamps, markers, flames, hanging)
    }

    internal fun createLandingLamps(): Entity = Entity().apply {
        setName("NextLandingEdgeLamps")
        components[TransformComponent::class.java]?.scaleVector = Vector3(.0001f)
        for (side in listOf(-1f, 1f)) {
            for (end in listOf(-1f, 1f)) {
                val x = side * .41f
                val z = end * .39f
                addChild(part("LandingLampHousing", Vector3(x, 0f, z), Vector3(.10f, .062f, .15f), metal))
                addChild(part("LandingLampLens", Vector3(x, .032f, z), Vector3(.067f, .018f, .113f), festiveWarm))
            }
        }
    }

    /** Chamber interiors share the contour's world origin. The entrance lantern keeps its rock socket. */
    internal fun createLandmark(landmark: ExpeditionLandmark): Entity = Entity().apply {
        setName("Expedition_${landmark.name}")
        val name = landmark.name.lowercase(java.util.Locale.ROOT)
        if (landmark != ExpeditionLandmark.LANTERN_LEDGE) {
            components[TransformComponent::class.java]?.apply {
                position = Vector3(ShaftBoundary.CENTER_X, -landmark.depth, ShaftBoundary.CENTER_Z)
                scaleVector = Vector3(.0001f)
            }
            addChild(Entity.load("asset://models/expedition/chambers/$name.glb"))
            return@apply
        }
        val theta = Math.toRadians(landmark.azimuth.toDouble())
        val nx = sin(theta).toFloat()
        val nz = cos(theta).toFloat()
        components[TransformComponent::class.java]?.apply {
            position = Vector3(ShaftBoundary.CENTER_X + ShaftBoundary.RADIUS_X * nx,
                -landmark.depth, ShaftBoundary.CENTER_Z + ShaftBoundary.RADIUS_Z * nz)
            val normalAngle = kotlin.math.atan2(-nx / ShaftBoundary.RADIUS_X, -nz / ShaftBoundary.RADIUS_Z)
            eulerAngles = EulerAngles(0f, Math.toDegrees(normalAngle.toDouble()).toFloat(), 0f)
            scaleVector = Vector3(.0001f)
        }
        addChild(Entity.load("asset://models/expedition/$name.glb"))
    }

    fun createAudioAnchor(name: String, position: Vector3): Entity = Entity().apply {
        setName(name)
        components[TransformComponent::class.java]?.position = position
    }

    internal fun infrastructurePart(name: String): Entity {
        val kit = infrastructureKit ?: Entity.load("asset://models/expedition/landing_infrastructure.glb")
            .also { infrastructureKit = it }
        val source = requireNotNull(kit.findEntity(name)) { "Missing infrastructure model $name" }
        return requireNotNull(source.clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true)))
    }

    fun createPlatform(platform: RunPlatform, readabilityMarks: MutableList<Entity>): Entity {
        return Entity().apply {
            setName("Platform_${platform.id}_${platform.kind}")
            addChild(infrastructurePart("Deck_${platform.theme.name}"))
            val accent = if (platform.theme == CaveTheme.SEDIMENTARY_CAVERNS) festiveGoldGlow else rockEdge
            repeat(3) { index ->
                val mark = part("DynamicReadability_$index", Vector3(0f), Vector3(.0001f), accent)
                addChild(mark)
                readabilityMarks += mark
            }
        }
    }

    /** Light colours per hazard kind for the glow pulses. */
    private fun hazardGlowColor(kind: HazardKind): Color4 = when (kind) {
        HazardKind.SPIKES -> Color4(1f, 0.18f, 0.06f, 1f)
        HazardKind.FLAME -> Color4(1f, 0.42f, 0.08f, 1f)
        HazardKind.PENDULUM -> Color4(1f, 0.82f, 0.28f, 1f)
        HazardKind.LAVA_POOL -> Color4(1f, 0.12f, 0.04f, 1f)
        HazardKind.FROST_FIELD -> Color4(0.36f, 0.72f, 1f, 1f)
    }

    fun createHazard(hazard: RunHazard): HazardVisualBundle {
        val glowColor = hazardGlowColor(hazard.kind)
        val light = Entity().apply {
            setName("HazardGlowLight_${hazard.id}")
            components.set(PointLightComponent(glowColor, 0f, 4.5f))
        }
        val flameTongues = mutableListOf<Entity>()
        val hazardEntity = when (hazard.kind) {
            HazardKind.SPIKES -> Entity().apply {
                setName("SpikeTrap_${hazard.id}")
                val source = spikeModel ?: Entity.load("asset://models/hazards/spike_trap.glb").also { spikeModel = it }
                addChild(requireNotNull(source.clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true))))
                addChild(part("SpikeWarning", Vector3(0f, -.64f, .37f), Vector3(.31f, .012f, .025f), danger))
            }
            HazardKind.PENDULUM -> Entity().apply {
                setName("Pendulum_${hazard.id}")
                addChild(ModelEntity(cylinder, metal).apply {
                    setName("PendulumChain")
                    components[TransformComponent::class.java]?.scaleVector = Vector3(0.16f, 1f, 0.16f)
                })
                addChild(ModelEntity(box, rock).apply {
                    setName("PendulumStoneWeight")
                    components[TransformComponent::class.java]?.apply {
                        position = Vector3(0f, -0.8f, 0f)
                        scaleVector = Vector3(.74f, .75f, .74f)
                        eulerAngles = EulerAngles(8f, 26f, -7f)
                    }
                })
                addChild(part("PendulumWarningBand", Vector3(0f, -0.8f, 0.48f), Vector3(0.52f, 0.07f, 0.035f), danger, EulerAngles(0f, 0f, 8f)))
            }
            HazardKind.FLAME -> Entity().apply {
                setName("FlameVent_${hazard.id}")
                addChild(ModelEntity(cylinder, metal).apply {
                    setName("VentPipe")
                    components[TransformComponent::class.java]?.apply {
                        position = Vector3(0f, -.35f, 0f)
                        scaleVector = Vector3(.78f, .30f, .78f)
                    }
                })
                addChild(ModelEntity(torus, rock).apply {
                    setName("VentStoneCollar")
                    components[TransformComponent::class.java]?.apply {
                        position = Vector3(0f, -.19f, 0f)
                        scaleVector = Vector3(.82f, .06f, .82f)
                    }
                })
                for (index in 0..2) {
                    val tongue = ModelEntity(cone, flameCore).apply {
                        setName("VentHeatJet$index")
                        components[TransformComponent::class.java]?.apply {
                            position = Vector3((index - 1) * .10f, .025f, 0f)
                            scaleVector = Vector3(.105f, .30f, .105f)
                            eulerAngles = EulerAngles(0f, index * 37f, (index - 1) * 8f)
                        }
                    }
                    addChild(tongue)
                    flameTongues += tongue
                }
            }
            HazardKind.FROST_FIELD -> Entity().apply {
                setName("FrostField_${hazard.id}")
                addChild(part("FrozenRockBed", Vector3(0f, -0.12f, 0f), Vector3(1f, 0.18f, 0.92f), rock))
                for (index in -2..2) addChild(ModelEntity(cone, glacialCrystal).apply {
                    setName("IceNeedle$index")
                    components[TransformComponent::class.java]?.apply {
                        position = Vector3(index * 0.2f, 0.12f + kotlin.math.abs(index) * 0.025f, (index % 2) * 0.16f)
                        scaleVector = Vector3(0.22f, 0.46f + kotlin.math.abs(index) * 0.08f, 0.22f)
                    }
                })
            }
            HazardKind.LAVA_POOL -> Entity().apply {
                setName("LavaPool_${hazard.id}")
                addChild(part("LavaRockCrust", Vector3(0f, -0.13f, 0f), Vector3(1f, 0.18f, 0.92f), rock))
                addChild(ModelEntity(cylinder, danger).apply {
                    setName("MoltenCore")
                    components[TransformComponent::class.java]?.apply {
                        position = Vector3(0f, 0.015f, 0f)
                        scaleVector = Vector3(0.82f, 0.06f, 0.72f)
                    }
                })
                for (index in -2..2) addChild(part("MagmaCrack$index", Vector3(index * 0.18f, 0.065f, index * -0.08f), Vector3(0.055f, 0.025f, 0.42f), if (index % 2 == 0) warning else danger, EulerAngles(0f, index * 17f, 0f)))
            }
        }
        return HazardVisualBundle(hazardEntity, HazardGlowBundle(light), flameTongues)
    }

    /** The loaded child retains its exporter +90 degree X rotation. */
    fun createThirdPersonAvatar(): Entity = Entity().apply {
        setName("PlayerAvatar_THIRD_PERSON")
        components[TransformComponent::class.java]?.scaleVector = Vector3(.0001f)
        addChild(Entity.load(THIRD_PERSON_EXPLORER_ASSET).apply { setName("ThirdPersonExplorerModel") })
    }

    fun createPickup(pickup: RunPickup): Entity {
        if (pickup.kind == PickupKind.HEART) return createHeartPickup()
        val source = pickupModels.getOrPut(pickup.kind) {
            Entity.load("asset://models/pickups/${pickup.kind.name.lowercase(java.util.Locale.ROOT)}.glb")
        }
        return Entity().apply {
            setName("Pickup_${pickup.id}_${pickup.kind}")
            addChild(requireNotNull(source.clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true))))
        }
    }

    /** Hearts are assembled from primitives: two lobes, a point and a soft rose core. */
    private fun createHeartPickup(): Entity = Entity().apply {
        setName("Pickup_Heart")
        for (side in listOf(-1f, 1f)) {
            addChild(ModelEntity(sphere, heartBody).apply {
                setName("HeartLobe")
                components[TransformComponent::class.java]?.apply {
                    position = Vector3(side * .21f, .13f, 0f)
                    scaleVector = Vector3(.50f)
                }
            })
        }
        addChild(ModelEntity(cone, heartBody).apply {
            setName("HeartPoint")
            components[TransformComponent::class.java]?.apply {
                position = Vector3(0f, -.18f, 0f)
                scaleVector = Vector3(.62f, .58f, .30f)
                eulerAngles = EulerAngles(0f, 0f, 180f)
            }
        })
        addChild(ModelEntity(sphere, heartShine).apply {
            setName("HeartCore")
            components[TransformComponent::class.java]?.apply {
                position = Vector3(0f, .06f, 0f)
                scaleVector = Vector3(.30f)
            }
        })
    }

    /** Drop clone sources cached against a previous stage's content host before rebuilding
     *  the world. The shared primitive/texture resources are intentionally kept. */
    fun resetStageCaches() {
        spikeModel?.destroy()
        spikeModel = null
        infrastructureKit?.destroy()
        infrastructureKit = null
        pickupModels.values.forEach { it.destroy() }
        pickupModels.clear()
    }

    fun createPickupSpark(index: Int): Entity = ModelEntity(if (index % 3 == 0) cone else sphere,
        if (index % 2 == 0) warning else rune).apply {
        setName("PickupSpark$index")
        components[TransformComponent::class.java]?.scaleVector = Vector3(.0001f)
    }

    fun createPickupRing(index: Int): Entity = ModelEntity(torus, if (index % 2 == 0) warning else rune).apply {
        setName("PickupShockwave$index")
        components[TransformComponent::class.java]?.scaleVector = Vector3(.0001f)
    }

    fun createLandingEffect(index: Int): Entity = ModelEntity(
        if (index % 3 == 0) cone else sphere,
        if (index % 4 == 0) rune else rockLight,
    ).apply {
        setName("LandingDust$index")
        components[TransformComponent::class.java]?.scaleVector = Vector3(0.0001f)
    }

    fun createRocketJet(index: Int): Entity = ModelEntity(sphere,
        if (index % 2 == 0) rocketPlume else rocketCore).apply { setName("NozzleExhaust$index") }

    fun createGuardianSegment(index: Int): Entity = ModelEntity(if (index == 0) sphere else guardianOrbit,
        if (index == 0) guardianSurface else guardianEdge).apply {
        setName("GuardianEnvelope$index")
        components[TransformComponent::class.java]?.scaleVector = Vector3(.0001f)
    }

    private fun part(
        name: String,
        position: Vector3,
        size: Vector3,
        material: Material,
        rotation: EulerAngles = EulerAngles(0f, 0f, 0f),
    ) =
        ModelEntity(box, material).apply {
            setName(name)
            components[TransformComponent::class.java]?.apply {
                this.position = position
                scaleVector = size
                eulerAngles = rotation
            }
        }

    private fun material(r: Float, g: Float, b: Float) =
        UnlitMaterial.create(BlendingMode.OPAQUE).apply { setBaseColor(Color4(r, g, b, 1f)) }

    private fun pbrMaterial(
        context: Context,
        textureStem: String,
        roughness: Float,
        metallic: Float,
    ): PhysicallyBasedMaterial {
        fun texture(suffix: String): TextureResource {
            val path = "textures/$textureStem$suffix.jpg"
            val bitmap = context.assets.open(path).use(BitmapFactory::decodeStream)
            return TextureResource.create(requireNotNull(bitmap) { "Unable to decode $path" })
        }
        return PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4.WHITE)
            setBaseColorTexture(texture("_Color"))
            setNormalTexture(texture("_NormalGL"))
            setRoughness(roughness)
            setRoughnessTexture(texture("_Roughness"))
            setMetallic(metallic)
            if (textureStem.startsWith("rock/") || textureStem.startsWith("wood/")) {
                setAmbientOcclusionTexture(texture("_AmbientOcclusion"))
            } else {
                setMetallicTexture(texture("_Metalness"))
            }
            setNormalScale(0.78f)
        }
    }

    private companion object {
        const val THIRD_PERSON_EXPLORER_ASSET = "asset://models/player/third_person_explorer_skinned.glb"
        const val ENTRANCE_X = -1.65f
        const val ENTRANCE_Z = -2.15f
    }
}

/** Local light on a hazard's physical body. No detached transparent geometry. */
data class HazardGlowBundle(val light: Entity)

/** Trailhead camp geometry plus the fixtures the lobby animates. */
class EntranceCamp(
    val root: Entity,
    val lamps: List<PointLightComponent>,
    val markers: List<Entity>,
    val flames: List<Entity>,
    val hanging: List<Entity>,
)

/** Hanging Christmas bauble: hanger root plus the independently pulsing ball. */
data class GiantOrnamentVisual(val root: Entity, val ball: Entity)

/** One physical hazard with its lamp and any vent geometry. */
data class HazardVisualBundle(
    val hazard: Entity,
    val glow: HazardGlowBundle,
    val flameTongues: List<Entity> = emptyList(),
)

/** Top-level fallback colour exposed for runtime HazardPhase drives (FallingRunSystem). */
fun hazardGlowFallbackColor(kind: HazardKind): Color4 = when (kind) {
    HazardKind.SPIKES -> Color4(1f, 0.18f, 0.06f, 1f)
    HazardKind.FLAME -> Color4(1f, 0.42f, 0.08f, 1f)
    HazardKind.PENDULUM -> Color4(1f, 0.82f, 0.28f, 1f)
    HazardKind.LAVA_POOL -> Color4(1f, 0.12f, 0.04f, 1f)
    HazardKind.FROST_FIELD -> Color4(0.36f, 0.72f, 1f, 1f)
}
