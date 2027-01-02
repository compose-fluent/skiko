package org.jetbrains.skiko.winui

import io.github.composefluent.winrt.runtime.ComWrappersSupport
import io.github.composefluent.winrt.runtime.InternalWinRTApi
import io.github.composefluent.winrt.runtime.acquireInterfaceReference
import io.github.composefluent.winrt.runtime.asWinRT
import microsoft.ui.xaml.automation.provider.IInvokeProvider
import microsoft.ui.xaml.automation.provider.IRangeValueProvider
import microsoft.ui.xaml.automation.provider.ISelectionItemProvider
import microsoft.ui.xaml.automation.provider.IValueProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WinUIAutomationProviderTest {
    private var node = WinUIAccessibilityNode(
        42, WinUIRect(0f, 0f, 20f, 10f), WinUIAccessibilityInfo(),
        value = "before", actions = setOf(WinUIAccessibilityAction.CLICK, WinUIAccessibilityAction.SET_TEXT),
    )
    private val requests = mutableListOf<WinUIAccessibilityActionRequest>()
    private var progress = 0.5
    private var selection = ""
    private val provider = object : WinUIAccessibilityPatternProvider {
        override fun snapshot() = WinUIAccessibilitySnapshot(node)
        override fun performAction(request: WinUIAccessibilityActionRequest) = requests.add(request)
        override fun range(nodeId: Long) = WinUIAccessibilityRange(progress, 0.0, 1.0, 0.1, 0.5) { progress = it }
        override fun selectionItem(nodeId: Long) = WinUIAccessibilitySelectionItem(
            select = { selection = "select" },
            addToSelection = { selection = "add" },
            removeFromSelection = { selection = "remove" },
        )
    }
    private fun model() = WinUIAccessibilityAutomationModel(
        WinUIAccessibilityTree.build(provider.snapshot()), { error("unexpected changes") }, provider::performAction,
    )
    private val patterns = WinUIAutomationPatterns(::model, { provider }) { null }
    private fun pattern(type: PatternInterface) = patterns.get(checkNotNull(model().root()), type)

    @OptIn(InternalWinRTApi::class)
    @Test
    fun invokeThroughAuthoredComInterface() {
        val invoke = checkNotNull(pattern(PatternInterface.Invoke))
        WinRT_WinUIInvokeProvider_TypeDetails.register()
        ComWrappersSupport.createCCWForObject(invoke).use { reference ->
            IInvokeProvider.wrap(acquireInterfaceReference(reference, IInvokeProvider.IID)).invoke()
        }
        assertEquals(WinUIAccessibilityActionRequest(42, WinUIAccessibilityAction.CLICK), requests.single())
        assertNull(pattern(PatternInterface.Toggle))
    }

    @Test
    fun cachedValueReadsLatestSnapshotAndHonorsReadOnly() {
        val value = checkNotNull(pattern(PatternInterface.Value)).asWinRT<IValueProvider>()
        assertFalse(value.isReadOnly)
        value.setValue("after")
        assertEquals(WinUIAccessibilityActionRequest(42, WinUIAccessibilityAction.SET_TEXT, "after"), requests.single())
        node = node.copy(value = "after", actions = emptySet(), state = WinUIAccessibilityState(editable = true))
        assertSame(value, pattern(PatternInterface.Value))
        assertEquals("after", value.value)
        assertTrue(value.isReadOnly)
        value.setValue("ignored")
        assertEquals(1, requests.size)
    }

    @Test
    fun exactRangeAndSelectionCallbacks() {
        val range = checkNotNull(pattern(PatternInterface.RangeValue)).asWinRT<IRangeValueProvider>()
        assertEquals(0.1, range.smallChange)
        range.setValue(0.7)
        range.setValue(1.5)
        assertEquals(0.7, range.value)
        val item = checkNotNull(pattern(PatternInterface.SelectionItem)).asWinRT<ISelectionItemProvider>()
        item.addToSelection()
        assertEquals("add", selection)
        item.select()
        assertEquals("select", selection)
        node = node.copy(state = WinUIAccessibilityState(selected = true))
        item.removeFromSelection()
        assertEquals("remove", selection)
    }
}
