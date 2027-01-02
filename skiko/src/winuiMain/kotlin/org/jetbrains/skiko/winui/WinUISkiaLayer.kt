package org.jetbrains.skiko.winui

import io.github.composefluent.winrt.runtime.asWinRT
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.PixelGeometry
import org.jetbrains.skia.runRestoringState
import org.jetbrains.skiko.GraphicsApi
import org.jetbrains.skiko.SkikoRenderDelegate
import windows.foundation.EventRegistrationToken
import kotlin.math.roundToInt

/**
 * AWT-free Skiko layer hosted by WinUI.
 *
 * Direct3D presents into a child composition visual below XAML overlays.
 */
class WinUISkiaLayer(
    override var renderDelegate: SkikoRenderDelegate? = null,
) : WinUISkiaLayerSurface {
    override var inputHandler: WinUIInputHandler? = null
    override var accessibilityProvider: WinUIAccessibilityProvider? = null
        set(value) {
            check(!isDisposed) { "WinUISkiaLayer is disposed" }
            field = value
            invalidateAccessibility()
        }

    private val uiThreadId = winuiCurrentThreadId()
    internal val dispatcherQueue: DispatcherQueue = currentXamlDispatcherQueue()
    private val hostPanel = createWinUISkiaHost()
    override val renderHost = hostPanel.renderHost
    private val platformInterop = WinUISkiaLayerPlatformInterop(this, renderHost)
    internal val keyboardTarget = hostPanel.keyboardTarget()
    private val inputInterop = createWinUIInputInterop(this, renderHost)
    private val accessibilityInterop = WinUIAccessibilityInterop(hostPanel.component)
    private val accessibilityActionHandler: (WinUIAccessibilityActionRequest) -> Boolean = { request ->
        accessibilityProvider?.performAction(request) == true
    }
    private var rootAccessibilityPeer: WinUISkiaAutomationPeer? = null
    private val accessibilityPeers = mutableMapOf<Long, WinUISkiaAutomationPeer>()
    private val renderDispatcher = WinUIRenderDispatcher(
        dispatcherQueue = dispatcherQueue,
        isDisposed = { isDisposed },
        renderNow = ::renderNow,
    )
    private var attachedWindowBinding: WinUISkiaWindowBinding? = null
    private var standaloneFrameScheduler: WinUIFrameScheduler? = null
    private var sizeChangedToken: EventRegistrationToken? = null
    private var root: XamlRoot? = null
    private var rootChangedToken: EventRegistrationToken? = null
    private var rasterScale = 1f
    private var hostWidth = 0f
    private var hostHeight = 0f

    /** Requested presentation format. Changing it recreates the swap chain on the next frame. */
    override var colorFormat: WinUISurfaceColorFormat = WinUISurfaceColorFormat.SRGB_8888
        set(value) {
            check(!isDisposed) { "WinUISkiaLayer is disposed" }
            if (field == value) return
            field = value
            needRender(throttledToVsync = false)
        }

    /** Negotiated format, or null before initialization and after disposal. */
    override val activeColorFormat: WinUISurfaceColorFormat?
        get() = if (isDisposed) null else platformInterop.activeColorFormat

    /** Whether any attached output of the active adapter currently reports HDR10 (PQ/BT.2020). */
    override fun isHdrOutputSupported(): Boolean = !isDisposed && platformInterop.isHdrOutputSupported()

    override fun hdrDisplayInfo(): WinUIHdrDisplayInfo? =
        if (isDisposed) null else platformInterop.getHdrDisplayInfo()

    override var transparency: Boolean = true
        set(value) {
            check(!isDisposed) { "WinUISkiaLayer is disposed" }
            if (field == value) return
            field = value
            needRender(throttledToVsync = false)
        }

    private var loadedToken: EventRegistrationToken? = null
    private var unloadedToken: EventRegistrationToken? = null
    private var drawScope: WinUILayerDrawScope? = null
    private var lastRenderedState: WinUILayerRenderState? = null
    private var lastInvalidatedState: WinUILayerRenderState? = null
    private var lastPlatformResult: WinUIPlatformRenderResult? = null
    private var lastRenderFailure: WinUILayerRenderFailure? = null
    private var renderVersion = 0L
    private var isDisposed = false
    private var hasLoadedForRender = false
    private var renderRequestedWhileUnloaded = false

    override var accessibilityInfo: WinUIAccessibilityInfo = WinUIAccessibilityInfo()
        set(value) {
            check(!isDisposed) { "WinUISkiaLayer is disposed" }
            field = value
            accessibilityInterop.update(value)
        }

    override val accessibilitySnapshot: WinUIAccessibilitySnapshot?
        get() = accessibilityInterop.snapshot

    override val accessibilityDiagnostics: WinUIAccessibilityDiagnostics
        get() = accessibilityInterop.currentDiagnostics

    internal val accessibilityChangeVersion: Long
        get() = accessibilityInterop.version

    init {
        hostPanel.bindLayer(this)
        hasLoadedForRender = hostPanel.component.isLoaded
        observeRoot()
        sizeChangedToken = renderHost.sizeChanged.add(SizeChangedEventHandler { _, _ ->
            if (root == null) observeRoot()
            updateHostSize()
            invalidateRender()
        })
        loadedToken = hostPanel.component.loaded.add(RoutedEventHandler { _, _ ->
            onLoaded()
        })
        unloadedToken = hostPanel.component.unloaded.add(RoutedEventHandler { _, _ ->
            onUnloaded()
        })
        hostPanel.enableTabFocus()
        accessibilityInterop.update(accessibilityInfo)
    }

    override val component: FrameworkElement
        get() = hostPanel.component

    override var renderApi: GraphicsApi
        get() = GraphicsApi.DIRECT3D
        set(value) {
            if (value != GraphicsApi.DIRECT3D) {
                throw UnsupportedOperationException("WinUISkiaLayer supports only ${GraphicsApi.DIRECT3D}.")
            }
        }

    override val contentScale: Float
        get() = drawScope?.contentScale ?: rasterScale

    override val pixelGeometry: PixelGeometry
        get() = PixelGeometry.UNKNOWN

    override var fullscreen: Boolean
        get() = true
        set(_) {
            throw UnsupportedOperationException("WinUISkiaLayer fullscreen mode is owned by the WinUI host.")
        }

    override val width: Float
        get() = hostWidth

    override val height: Float
        get() = hostHeight

    override val focusState: WinUIFocusState
        get() = keyboardTarget.focusState.toWinUIFocusState()

    override fun attachTo(container: Any) {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        val window = container.toWinUIWindowOrNull()
            ?: throw IllegalArgumentException(
                "WinUISkiaLayer.attachTo expects a XAML Window, got ${container::class.qualifiedName}."
            )
        detach()
        attachedWindowBinding = window.hostWinUISkiaLayer(
            layer = this,
            closeLayerOnWindowClosed = false,
        )
    }

    override fun detach() {
        attachedWindowBinding?.close()
        attachedWindowBinding = null
        standaloneFrameScheduler?.close()
        standaloneFrameScheduler = null
    }

    override fun requestFocus(focusState: WinUIFocusState): Boolean {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        return focusState.toFocusState()?.let(keyboardTarget::focus) ?: false
    }

    override fun startFrameScheduler(): WinUIFrameScheduler {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        val scheduler = attachedWindowBinding?.frameScheduler()
            ?: (standaloneFrameScheduler ?: WinUIFrameScheduler(this, dispatcherQueue = dispatcherQueue).also { scheduler ->
                standaloneFrameScheduler = scheduler
            })
        if (isReadyForRender) {
            scheduler.start()
        }
        return scheduler
    }

    override fun needRender(throttledToVsync: Boolean) {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        if (winuiCurrentThreadId() == uiThreadId && !isReadyForRender) {
            renderRequestedWhileUnloaded = true
            return
        }
        renderDispatcher.needRender(throttledToVsync)
    }

    override fun updateTextInputState(
        text: String,
        selection: WinUITextRange,
        compositionRange: WinUITextRange,
    ) {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        inputInterop.updateTextInputState(text, selection, compositionRange)
    }

    override fun updateTextInputLayout(bounds: WinUITextLayoutBounds) {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        inputInterop.updateTextInputLayout(bounds)
    }

    override fun notifyTextInputLayoutChanged() {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        inputInterop.notifyTextInputLayoutChanged()
    }

    override fun invalidateAccessibility() {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        val previousSnapshot = accessibilityInterop.snapshot
        val snapshot = accessibilityProvider?.snapshot()
        accessibilityInterop.updateSnapshot(
            snapshot = snapshot,
            changes = WinUIAccessibilityDiff.changes(
                oldSnapshot = previousSnapshot,
                newSnapshot = snapshot,
            ),
        )
        pruneAccessibilityPeers()
    }

    override fun notifyAccessibilityChanged(change: WinUIAccessibilityChange) {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        accessibilityInterop.updateSnapshot(
            snapshot = accessibilityProvider?.snapshot(),
            change = change,
        )
        pruneAccessibilityPeers()
    }

    override fun accessibilityRootNode(): WinUIAccessibilityNode? {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        return accessibilityInterop.rootNode()
    }

    override fun accessibilityNode(nodeId: Long): WinUIAccessibilityNode? {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        return accessibilityInterop.findNode(nodeId)
    }

    override fun accessibilityParent(nodeId: Long): WinUIAccessibilityNode? {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        return accessibilityInterop.parentOf(nodeId)
    }

    override fun accessibilityChildren(nodeId: Long): List<WinUIAccessibilityNode> {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        return accessibilityInterop.childrenOf(nodeId)
    }

    override fun accessibilityNodeAt(x: Float, y: Float): WinUIAccessibilityNode? {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        return accessibilityInterop.hitTest(x, y)
    }

    override fun accessibilityFocusedNode(): WinUIAccessibilityNode? {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        return accessibilityInterop.focusedNode()
    }

    override fun moveAccessibilityFocus(direction: WinUIAccessibilityFocusDirection): Boolean {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        val target = accessibilityInterop.focusTarget(direction) ?: return false
        return requestAccessibilityFocus(target.id)
    }

    override fun requestAccessibilityFocus(nodeId: Long): Boolean {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        val target = accessibilityInterop.findNode(nodeId) ?: return false
        if (!target.state.enabled || !target.state.focusable) {
            return false
        }
        val handled = performAccessibilityAction(nodeId, WinUIAccessibilityAction.FOCUS)
        if (handled) {
            notifyAccessibilityChanged(
                WinUIAccessibilityChange(
                    type = WinUIAccessibilityChangeType.FOCUS_CHANGED,
                    nodeId = nodeId,
                )
            )
        }
        return handled
    }

    override fun performAccessibilityAction(
        nodeId: Long,
        action: WinUIAccessibilityAction,
        text: String?,
    ): Boolean {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        return accessibilityProvider?.performAction(
            WinUIAccessibilityActionRequest(
                nodeId = nodeId,
                action = action,
                text = text,
            )
        ) == true
    }

    internal fun consumeAccessibilityChanges(afterVersion: Long): WinUIAccessibilityChanges =
        accessibilityInterop.consumeChanges(afterVersion)

    internal val accessibilityAutomationModel: WinUIAccessibilityAutomationModel
        get() = accessibilityInterop.automationModel(accessibilityActionHandler)

    internal val automationPeerCreateCount: Int
        get() = hostPanel.automationPeerCreateCount

    // UI Automation navigates between the same logical nodes repeatedly. Reusing their COM
    // identities avoids retaining a new authored peer and child collection on every query.
    internal fun accessibilityPeer(nodeId: Long? = null): WinUISkiaAutomationPeer {
        if (nodeId == null || nodeId == accessibilityInterop.rootNode()?.id) {
            return rootAccessibilityPeer ?: WinUISkiaAutomationPeer(this).also {
                rootAccessibilityPeer = it
            }
        }
        return accessibilityPeers.getOrPut(nodeId) {
            WinUISkiaAutomationPeer(this, nodeId)
        }
    }

    private fun pruneAccessibilityPeers() {
        accessibilityPeers.keys.removeAll { nodeId ->
            accessibilityInterop.findNode(nodeId) == null
        }
    }

    override val renderDiagnostics: WinUILayerRenderDiagnostics
        get() = WinUILayerRenderDiagnostics(
            renderVersion = renderVersion,
            lastRenderedState = lastRenderedState,
            pendingInvalidatedState = lastInvalidatedState,
            lastPlatformResult = lastPlatformResult,
            lastFailure = lastRenderFailure,
        )

    /**
     * The Direct3D 12 device, queue and Skia context this layer renders with, for libraries that
     * draw their own GPU resources through Skia (see [WinUIDirect3DInterop]).
     *
     * Null until the first frame created the device, and again after [close]. The same instance is
     * returned while the device lives; compare identities (or check [WinUIDirect3DInterop.isValid])
     * to notice a replacement. UI thread only.
     */
    val direct3DInterop: WinUIDirect3DInterop?
        get() = if (isDisposed) null else platformInterop.direct3DInterop

    private fun invalidateRender() {
        if (!isReadyForRender) {
            renderRequestedWhileUnloaded = true
            return
        }
        // Keep resize immediate, but let the queued frame sample the final dimensions of a burst.
        if (lastInvalidatedState != null) return
        val state = currentRenderState() ?: return
        if (!renderRequestedWhileUnloaded && state == lastRenderedState) return
        renderRequestedWhileUnloaded = false
        lastInvalidatedState = state
        renderDispatcher.scheduleRender(throttledToVsync = false)
    }

    @Deprecated(
        message = "Use needRender() instead",
        replaceWith = ReplaceWith("needRender()"),
    )
    override fun needRedraw() {
        needRender()
    }

    /**
     * Renders the content straight into [canvas], the back buffer of the swap chain.
     *
     * The frame is rendered on the UI thread, where the content is produced as well: recording it
     * into a picture first and playing that back, as the AWT layer does to hand frames to its render
     * thread, would only draw everything twice.
     */
    internal fun renderInto(canvas: Canvas, nanoTime: Long) {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        val scope = drawScope ?: throw IllegalStateException("WinUISkiaLayer.renderInto() is only valid inside native render.")
        // Swap-chain canvases are reused. Keep a delegate's transforms and clips within this frame.
        canvas.runRestoringState {
            renderDelegate?.onRender(
                canvas = canvas,
                width = scope.width,
                height = scope.height,
                nanoTime = nanoTime,
            )
        }
    }

    internal inline fun inDrawScope(
        width: Int,
        height: Int,
        contentScale: Float,
        nanoTime: Long,
        block: () -> Unit,
    ) {
        check(!isDisposed) { "WinUISkiaLayer is disposed" }
        val previous = drawScope
        drawScope = WinUILayerDrawScope(
            width = width,
            height = height,
            contentScale = contentScale,
            nanoTime = nanoTime,
        )
        try {
            block()
        } finally {
            drawScope = previous
        }
    }

    override fun dispose() {
        close()
    }

    override fun close() {
        if (isDisposed) {
            return
        }
        detach()
        isDisposed = true
        sizeChangedToken?.let(renderHost.sizeChanged::remove)
        sizeChangedToken = null
        detachRoot()
        loadedToken?.let(hostPanel.component.loaded::remove)
        loadedToken = null
        unloadedToken?.let(hostPanel.component.unloaded::remove)
        unloadedToken = null
        inputInterop.close()
        accessibilityInterop.close()
        accessibilityPeers.clear()
        rootAccessibilityPeer = null
        renderDispatcher.close()
        platformInterop.close()
        lastRenderedState = null
        lastInvalidatedState = null
        lastPlatformResult = null
        lastRenderFailure = null
        renderVersion = 0L
        hasLoadedForRender = false
        renderRequestedWhileUnloaded = false
    }

    private fun renderNow(throttledToVsync: Boolean) {
        lastInvalidatedState = null
        if (!isReadyForRender) {
            renderRequestedWhileUnloaded = true
            return
        }
        val state = currentRenderState()
        if (state == null) {
            renderRequestedWhileUnloaded = true
            return
        }
        val platformResult = try {
            platformInterop.render(
                width = state.scaledWidth,
                height = state.scaledHeight,
                contentScale = state.contentScale,
                throttledToVsync = throttledToVsync,
            )
        } catch (throwable: Throwable) {
            lastRenderFailure = throwable.toRenderFailure(
                state = state,
                throttledToVsync = throttledToVsync,
                renderVersion = renderVersion,
            )
            throw throwable
        }
        lastPlatformResult = platformResult
        lastRenderedState = state
        lastRenderFailure = null
        renderVersion += 1
    }

    private fun currentRenderState(scale: Float = contentScale): WinUILayerRenderState? {
        val logicalWidth = hostWidth
        val logicalHeight = hostHeight
        val scaledWidth = (logicalWidth * scale).roundToInt()
        val scaledHeight = (logicalHeight * scale).roundToInt()
        if (scaledWidth <= 0 || scaledHeight <= 0) {
            return null
        }
        return WinUILayerRenderState(
            logicalWidth = logicalWidth,
            logicalHeight = logicalHeight,
            scaledWidth = scaledWidth,
            scaledHeight = scaledHeight,
            contentScale = scale,
        )
    }

    private val isReadyForRender: Boolean
        get() = !isDisposed && (hasLoadedForRender || attachedWindowBinding != null)

    private fun onLoaded() {
        if (!isDisposed) {
            hasLoadedForRender = true
            observeRoot()
            updateHostSize()
            invalidateRender()
        }
    }

    private fun onUnloaded() {
        if (isDisposed) {
            return
        }
        detachRoot()
        hasLoadedForRender = false
        attachedWindowBinding?.stopFrameScheduler()
        standaloneFrameScheduler?.stop()
        renderRequestedWhileUnloaded = true
    }

    private fun updateHostSize() {
        val width = renderHost.actualWidth.toFloat()
        val height = renderHost.actualHeight.toFloat()
        if (width == hostWidth && height == hostHeight) return
        hostWidth = width
        hostHeight = height
        updateVisualSize()
    }

    private fun updateVisualSize() {
        platformInterop.resize((hostWidth * rasterScale).roundToInt(), (hostHeight * rasterScale).roundToInt())
    }

    private fun observeRoot() {
        detachRoot()
        val current = renderHost.xamlRoot ?: return
        root = current
        rootChangedToken = current.changed.add { _, _ ->
            if (updateScale(current)) invalidateRender()
        }
        updateScale(current)
    }

    private fun updateScale(current: XamlRoot): Boolean {
        val scale = current.rasterizationScale.toFloat().takeIf { it.isFinite() && it > 0f } ?: 1f
        if (scale == rasterScale) return false
        rasterScale = scale
        updateVisualSize()
        return true
    }

    private fun detachRoot() {
        rootChangedToken?.let { root?.changed?.remove(it) }
        rootChangedToken = null
        root = null
    }

    private fun Any.toWinUIWindowOrNull(): Window? =
        runCatching { asWinRT<Window>() }.getOrNull()

    private fun Throwable.toRenderFailure(
        state: WinUILayerRenderState,
        throttledToVsync: Boolean,
        renderVersion: Long,
    ): WinUILayerRenderFailure =
        WinUILayerRenderFailure(
            state = state,
            throttledToVsync = throttledToVsync,
            renderVersion = renderVersion,
            exceptionClass = this::class.qualifiedName ?: this::class.simpleName ?: "Throwable",
            message = message,
            causeClass = cause?.let { it::class.qualifiedName ?: it::class.simpleName ?: "Throwable" },
            causeMessage = cause?.message,
        )
}

internal class WinUILayerDrawScope(
    val width: Int,
    val height: Int,
    val contentScale: Float,
    val nanoTime: Long,
) {
    val logicalWidth: Int
        get() = (width / contentScale).toInt()

    val logicalHeight: Int
        get() = (height / contentScale).toInt()
}
