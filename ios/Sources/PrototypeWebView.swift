// The shared ui/ prototype inside a WKWebView (issue #8).
//
// The build copies the repo-root ui/ folder into the app bundle (see
// project.yml). This view loads its index.html with read access to the folder
// so the page's own scripts, styles and i18n files resolve. Nothing here talks
// to USB, the goggles or the screen; that native side comes in later tasks.

import WebKit
import SwiftUI

struct PrototypeWebView: UIViewRepresentable {
    func makeUIView(context: Context) -> WKWebView {
        let webView = WKWebView()
        Self.loadPrototype(into: webView)
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    // The bundle may hold the shared UI under a "ui" subfolder or at the root,
    // depending on how the folder reference resolves. Look for index.html in
    // both places and give the web view read access to whichever folder holds
    // it. If it is missing, say so plainly rather than showing a blank page.
    static func loadPrototype(into webView: WKWebView) {
        let candidates = [
            Bundle.main.url(forResource: "index", withExtension: "html", subdirectory: "ui"),
            Bundle.main.url(forResource: "index", withExtension: "html"),
        ].compactMap { $0 }
        guard let indexURL = candidates.first else {
            webView.loadHTMLString(missingUIPage, baseURL: nil)
            return
        }
        webView.loadFileURL(indexURL, allowingReadAccessTo: indexURL.deletingLastPathComponent())
    }

    private static let missingUIPage = """
    <!DOCTYPE html>
    <html lang="en">
    <head><meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Shramko Goggles Link for iPhone</title>
    </head>
    <body style="font-family:-apple-system,sans-serif;padding:2rem;text-align:center">
    <h1>Shramko Goggles Link for iPhone</h1>
    <p>The shared <code>ui/</code> folder was not found in the app bundle.</p>
    <p>Build the app from the <code>ios/</code> folder with XcodeGen so the
    <code>ui/</code> folder is copied into the bundle (see <code>ios/README.md</code>).</p>
    <p><strong>Prototype: does not stream yet.</strong></p>
    </body>
    </html>
    """
}