// Shramko Goggles Link for iPhone — the app shell (issue #8).
//
// Part of Shramko Goggles Link Mobile (AGPL-3.0-or-later), the sibling of
// Shramko Goggles Link. This is the first iPhone shell: it shows the shared
// ui/ prototype in a WKWebView. It does nothing with the screen yet — finding
// the goggles, screen capture and streaming arrive in later tasks (#9, #14)
// through a small native bridge. The page itself never talks to a device.

import SwiftUI

@main
struct ShramkoGogglesLinkiPhoneApp: App {
    var body: some Scene {
        WindowGroup {
            PrototypeWebView()
                .ignoresSafeArea()
        }
    }
}