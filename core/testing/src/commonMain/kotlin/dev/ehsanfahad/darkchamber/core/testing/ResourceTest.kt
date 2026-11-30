package dev.ehsanfahad.darkchamber.core.testing

/**
 * The base of a test that reads Compose Multiplatform resources but draws nothing — a copy test
 * checking the English a function's text resolves to. The same class as [UiTest], under a name that
 * says what the test needs: on the Android host, reading a resource asks the Android framework for
 * the device's configuration, which only Robolectric provides there. On the iOS simulator it needs
 * nothing.
 */
typealias ResourceTest = UiTest
