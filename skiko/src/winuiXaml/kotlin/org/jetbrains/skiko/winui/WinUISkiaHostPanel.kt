package org.jetbrains.skiko.winui

import microsoft.ui.xaml.controls.Grid
import windows.foundation.Rect
import windows.foundation.Size

internal interface WinUISkiaHost {
    val component: FrameworkElement
    val renderPanel: SwapChainPanel
    val automationPeerCreateCount: Int

    fun bindLayer(layer: WinUISkiaLayer)
}

class WinUISkiaHostPanel : Grid(), WinUISkiaHost {
    override val component: FrameworkElement by lazy { wrapForFocus(this) }

    override val renderPanel: SwapChainPanel = SwapChainPanel()

    internal var automationPeerCreatedCount: Int = 0
        private set

    override val automationPeerCreateCount: Int
        get() = automationPeerCreatedCount

    private var layer: WinUISkiaLayer? = null

    init {
        // 8bb9b640: after resize, a full-size opaque SwapChainPanel can be promoted to an
        // independent opaque composition path that ignores DXGI_ALPHA_MODE_PREMULTIPLIED
        // and breaks MicaBackdrop/DesktopAcrylicBackdrop. Keep opacity just below 1.
        renderPanel.opacity = 0.999999
        children.add(renderPanel)
    }

    override fun bindLayer(layer: WinUISkiaLayer) {
        check(this.layer == null || this.layer === layer) {
            "WinUISkiaHostPanel is already bound to another WinUISkiaLayer."
        }
        this.layer = layer
    }

    override fun onCreateAutomationPeer(): AutomationPeer? {
        automationPeerCreatedCount += 1
        return layer?.accessibilityPeer() ?: super.onCreateAutomationPeer()
    }

    override fun measureOverride(availableSize: Size): Size {
        renderPanel.measure(availableSize)
        return availableSize
    }

    override fun arrangeOverride(finalSize: Size): Size {
        renderPanel.arrange(Rect(0f, 0f, finalSize.width, finalSize.height))
        return finalSize
    }
}

internal expect fun createWinUISkiaHost(): WinUISkiaHost
