import SwiftUI
import WebKit

/// Drives the sign-in WebView and hands the harvested cookies back when a
/// usable Google session is present.
@MainActor
final class SignInWebController: NSObject, ObservableObject, WKNavigationDelegate {
    weak var webView: WKWebView?
    var onDone: ((String) -> Void)?
    var onCancel: (() -> Void)?
    @Published var hint: String? = nil

    private var finishing = false

    func attemptFinish(auto: Bool) {
        if finishing { return }
        Task { @MainActor in
            let cookies = await YouTubeCookies.harvestFromWebView()
            if YouTubeCookies.hasSession(cookies) {
                self.finishing = true
                Diag.shared.i("SignIn", "session captured (\(cookies.count) chars)")
                self.onDone?(cookies)
            } else if !auto {
                self.hint = "Finish signing in to Google, then tap Done."
            }
        }
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        let host = webView.url?.host ?? ""
        Diag.shared.i("SignIn", "finished on \(host)")
        // Google sets SAPISID on the YouTube domain only after a successful
        // login, whatever language the page title is in.
        if YouTubeCookies.isYouTubeDomain(host) {
            attemptFinish(auto: true)
            return
        }
        let title = webView.title ?? ""
        if host == "music.youtube.com" && title.localizedCaseInsensitiveContains("YouTube Music") {
            attemptFinish(auto: true)
        }
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        let ns = error as NSError
        if ns.code != NSURLErrorCancelled {
            Diag.shared.w("SignIn", "page error \(ns.code)")
        }
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        Diag.shared.w("SignIn", "renderer stopped")
        onCancel?()
    }
}

@MainActor
private struct SignInWebView: UIViewRepresentable {
    let controller: SignInWebController
    let onDone: (String) -> Void
    let onCancel: () -> Void

    func makeCoordinator() -> SignInWebController {
        controller
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = WKWebsiteDataStore.default()
        config.preferences.javaScriptCanOpenWindowsAutomatically = true
        let web = WKWebView(frame: .zero, configuration: config)
        web.navigationDelegate = context.coordinator
        web.allowsBackForwardNavigationGestures = true
        web.backgroundColor = .black
        web.isOpaque = false
        web.customUserAgent = YouTubeCookies.signInUserAgent
        context.coordinator.webView = web
        context.coordinator.onDone = onDone
        context.coordinator.onCancel = onCancel
        if let url = URL(string: YouTubeCookies.signInStartUrl) {
            Diag.shared.i("SignIn", "opening sign-in page")
            web.load(URLRequest(url: url))
        }
        return web
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        context.coordinator.onDone = onDone
        context.coordinator.onCancel = onCancel
    }
}

/// Visible Google sign-in page. Search and streaming never need this; it
/// exists only so the app can load the user's own YouTube Music playlists.
/// Cookies stay in the Keychain and are only sent to YouTube Music hosts.
@MainActor
struct YouTubeSignInView: View {
    let onSignedIn: (String) -> Void
    let onCancel: () -> Void
    @StateObject private var controller = SignInWebController()

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Sign in to YouTube Music")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(.white)
                    if let hint = controller.hint {
                        Text(hint)
                            .font(.system(size: 11))
                            .foregroundColor(Color(argb: 0xFFFFB74D))
                            .lineLimit(2)
                    }
                }
                Spacer()
                Button("Cancel") {
                    onCancel()
                }
                .font(.system(size: 15))
                .foregroundColor(Color(argb: 0xFF8E8E93))
                Button("Done") {
                    controller.attemptFinish(auto: false)
                }
                .font(.system(size: 15, weight: .semibold))
                .foregroundColor(Color(argb: 0xFF4FB3FF))
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(Color.black)

            SignInWebView(
                controller: controller,
                onDone: { cookies in
                    Diag.shared.i("SignIn", "sign-in completed")
                    onSignedIn(cookies)
                },
                onCancel: onCancel
            )
        }
        .background(Color.black.ignoresSafeArea())
        .preferredColorScheme(.dark)
    }
}
