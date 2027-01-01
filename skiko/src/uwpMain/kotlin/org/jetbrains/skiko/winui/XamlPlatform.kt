package org.jetbrains.skiko.winui

import io.github.composefluent.winrt.runtime.asWinRT

// Bind the shared layer to one XAML framework per library.
internal typealias DispatcherQueue = windows.system.DispatcherQueue
internal typealias DispatcherQueueHandler = windows.system.DispatcherQueueHandler
internal typealias DispatcherQueueTimer = windows.system.DispatcherQueueTimer
internal typealias PointerDeviceType = windows.devices.input.PointerDeviceType
internal typealias PointerPoint = windows.ui.input.PointerPoint
internal typealias PointerPointProperties = windows.ui.input.PointerPointProperties
internal typealias PointerUpdateKind = windows.ui.input.PointerUpdateKind
internal typealias FocusState = windows.ui.xaml.FocusState
internal typealias FrameworkElement = windows.ui.xaml.FrameworkElement
internal typealias RoutedEventHandler = windows.ui.xaml.RoutedEventHandler
internal typealias SizeChangedEventHandler = windows.ui.xaml.SizeChangedEventHandler
internal typealias UIElement = windows.ui.xaml.UIElement
internal typealias Window = windows.ui.xaml.Window
internal typealias AutomationProperties = windows.ui.xaml.automation.AutomationProperties
internal typealias AccessibilityView = windows.ui.xaml.automation.peers.AccessibilityView
internal typealias AutomationControlType = windows.ui.xaml.automation.peers.AutomationControlType
internal typealias AutomationEvents = windows.ui.xaml.automation.peers.AutomationEvents
internal typealias AutomationLiveSetting = windows.ui.xaml.automation.peers.AutomationLiveSetting
internal typealias AutomationNavigationDirection = windows.ui.xaml.automation.peers.AutomationNavigationDirection
internal typealias AutomationOrientation = windows.ui.xaml.automation.peers.AutomationOrientation
internal typealias AutomationPeer = windows.ui.xaml.automation.peers.AutomationPeer
internal typealias AutomationStructureChangeType = windows.ui.xaml.automation.peers.AutomationStructureChangeType
internal typealias PatternInterface = windows.ui.xaml.automation.peers.PatternInterface
internal typealias Grid = windows.ui.xaml.controls.Grid
internal typealias XamlRoot = windows.ui.xaml.XamlRoot
internal typealias SolidColorBrush = windows.ui.xaml.media.SolidColorBrush
internal typealias ElementCompositionPreview = windows.ui.xaml.hosting.ElementCompositionPreview
internal typealias ICompositionSurface = windows.ui.composition.ICompositionSurface
internal typealias CompositionStretch = windows.ui.composition.CompositionStretch
internal typealias CharacterReceivedRoutedEventArgs = windows.ui.xaml.input.CharacterReceivedRoutedEventArgs
internal typealias KeyEventHandler = windows.ui.xaml.input.KeyEventHandler
internal typealias KeyRoutedEventArgs = windows.ui.xaml.input.KeyRoutedEventArgs
internal typealias PointerEventHandler = windows.ui.xaml.input.PointerEventHandler
internal typealias PointerRoutedEventArgs = windows.ui.xaml.input.PointerRoutedEventArgs
internal typealias CompositionTarget = windows.ui.xaml.media.CompositionTarget

// windows.ui.composition.interop.h, ICompositorInterop
internal const val compositorInteropId = "25297D5C-3AD4-4C9C-B5CF-E36A38512330"
internal const val isUwpCompositor = true

internal fun PointerPoint.winuiDeviceType(): WinUIPointerDeviceType =
    pointerDevice?.pointerDeviceType?.toWinUIDeviceType() ?: WinUIPointerDeviceType.UNKNOWN

// UWP only exposes Focus and IsTabStop on Control. The panel keeps pointer capture.
internal fun wrapForFocus(grid: Grid): FrameworkElement =
    windows.ui.xaml.controls.UserControl().apply { content = grid }

internal fun WinUISkiaHost.keyboardTarget() = component.asWinRT<windows.ui.xaml.controls.UserControl>()

internal fun WinUISkiaHost.enableTabFocus() {
    keyboardTarget().isTabStop = true
}

private val supportsAutomationControlType by lazy {
    windows.foundation.metadata.ApiInformation.isMethodPresent(
        "Windows.UI.Xaml.Automation.AutomationProperties", "SetAutomationControlType"
    )
}

internal fun setXamlControlType(element: UIElement, type: AutomationControlType) {
    if (supportsAutomationControlType) {
        AutomationProperties.setAutomationControlType(element, type)
    }
}
