package com.hrslauncher.ui.showcase

import android.content.Context
import android.opengl.Matrix
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * Draws one glTF/GLB 3D model on a see-through surface and turns it slowly around, with a sun light
 * and soft ambient light. Models with animations also play their first animation.
 */
class ModelSpinner(context: Context) : FrameLayout(context), Choreographer.FrameCallback {
    private val textureView = TextureView(context)
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val engine: Engine
    private val renderer: Renderer
    private val scene: Scene
    private val view: View
    private val camera: Camera
    private val cameraEntity: Int
    private val sun: Int
    private val ibl: IndirectLight
    private val materials: UbershaderProvider
    private val loader: AssetLoader
    private val resources: ResourceLoader
    private var swapChain: SwapChain? = null
    private var asset: FilamentAsset? = null
    private var shownPath: String? = null
    private var loadToken = 0
    private var startNanos = 0L
    private var running = false
    private var destroyed = false
    /** Angle, tilt and spin speed (size and place are the view's own size and position). */
    var pose = com.hrslauncher.data.ModelPose()
    private val model = FloatArray(16)
    private val tmp = FloatArray(16)

    init {
        ensureInit()
        engine = Engine.create()
        renderer = engine.createRenderer()
        scene = engine.createScene()
        view = engine.createView()
        cameraEntity = EntityManager.get().create()
        camera = engine.createCamera(cameraEntity)
        view.scene = scene
        view.camera = camera
        view.blendMode = View.BlendMode.TRANSLUCENT
        renderer.clearOptions = Renderer.ClearOptions().apply { clear = true; clearColor = floatArrayOf(0f, 0f, 0f, 0f) }
        camera.lookAt(0.0, 0.15, 4.4, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)

        sun = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.SUN)
            .color(1f, 0.97f, 0.93f).intensity(95_000f).direction(0.45f, -1f, -0.7f).castShadows(false)
            .build(engine, sun)
        scene.addEntity(sun)
        ibl = IndirectLight.Builder().irradiance(1, floatArrayOf(0.95f, 0.95f, 1f)).intensity(28_000f).build(engine)
        scene.indirectLight = ibl

        materials = UbershaderProvider(engine)
        loader = AssetLoader(engine, materials, EntityManager.get())
        resources = ResourceLoader(engine)

        uiHelper.isOpaque = false
        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags)
            }
            override fun onDetachedFromSurface() {
                swapChain?.let { engine.destroySwapChain(it); engine.flushAndWait() }
                swapChain = null
            }
            override fun onResized(width: Int, height: Int) {
                view.viewport = Viewport(0, 0, width, height)
                camera.setProjection(32.0, width.toDouble() / max(1, height), 0.05, 50.0, Camera.Fov.VERTICAL)
            }
        }
        uiHelper.attachTo(textureView)
        addView(textureView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // draw every frame until destroy() (not tied to window attach, which Compose may not report to this view)
        running = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    /** Shows this model (null hides it). Reading the file happens off the main thread. */
    fun show(path: String?) {
        if (path == shownPath || destroyed) return
        shownPath = path
        val token = ++loadToken
        clearAsset()
        if (path == null) return
        thread(name = "model-read") {
            val bytes = runCatching { File(path).readBytes() }.getOrNull() ?: return@thread
            post {
                if (destroyed || token != loadToken) return@post
                val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).also { it.flip() }
                val a = runCatching { loader.createAsset(buf) }.onFailure { android.util.Log.e("ModelSpinner", "createAsset failed", it) }.getOrNull()
                if (a == null) { android.util.Log.e("ModelSpinner", "no asset from $path (${bytes.size} bytes)"); return@post }
                runCatching { resources.loadResources(a) }
                a.releaseSourceData()
                scene.addEntities(a.entities)
                asset = a
                startNanos = 0L
            }
        }
    }

    private fun clearAsset() {
        asset?.let { scene.removeEntities(it.entities); loader.destroyAsset(it) }
        asset = null
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running || destroyed) return
        Choreographer.getInstance().postFrameCallback(this)
        val a = asset
        if (a != null) {
            if (startNanos == 0L) startNanos = frameTimeNanos
            val t = (frameTimeNanos - startNanos) / 1e9f
            // fit the model in a unit-size box at the origin, then turn it slowly around
            val box = a.boundingBox
            val c = box.center
            val h = box.halfExtent
            val s = 0.92f / max(0.0001f, maxOf(h[0], h[1], h[2]))
            Matrix.setIdentityM(model, 0)
            Matrix.rotateM(model, 0, pose.turn + t * pose.spin, 0f, 1f, 0f)
            Matrix.rotateM(tmp.also { Matrix.setIdentityM(it, 0) }, 0, pose.tilt, 1f, 0f, 0f)
            Matrix.multiplyMM(model, 0, tmp, 0, model.copyOf(), 0)
            Matrix.scaleM(model, 0, s, s, s)
            Matrix.translateM(model, 0, -c[0], -c[1], -c[2])
            val tm = engine.transformManager
            tm.setTransform(tm.getInstance(a.root), model)
            a.instance.animator?.let { an ->
                if (an.animationCount > 0) {
                    an.applyAnimation(0, t % an.getAnimationDuration(0).coerceAtLeast(0.01f))
                    an.updateBoneMatrices()
                }
            }
        }
        val sc = swapChain
        if (sc == null) return
        if (uiHelper.isReadyToRender && renderer.beginFrame(sc, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    /** Frees everything. Call once when the view goes away. */
    fun destroy() {
        if (destroyed) return
        destroyed = true
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
        uiHelper.detach()
        clearAsset()
        resources.destroy()
        loader.destroy()
        materials.destroyMaterials()
        materials.destroy()
        engine.destroyIndirectLight(ibl)
        engine.destroyEntity(sun)
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyScene(scene)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
        engine.destroy()
    }

    companion object {
        private var initDone = false
        fun ensureInit() { if (!initDone) { Gltfio.init(); initDone = true } }
    }
}
