import SwiftUI
import UIKit
import WebKit

enum CockpitTheme {
    static let bg = Color(rgb: 0x000000)
    static let card = Color(rgb: 0x13151A)
    static let fill = Color(rgb: 0x1D2028)
    static let stroke = Color.white.opacity(0.08)
    static let text = Color.white
    static let sub = Color.white.opacity(0.58)
    static let muted = Color.white.opacity(0.36)
    static let warn = Color(rgb: 0xFF9F43)
    static let danger = Color(rgb: 0xFF5A65)
    static let ok = Color(rgb: 0x38D996)
}

/// Press-and-hold 0.5s action button with animated circular ring (CocoKey 4.4.0 style).
struct HoldActionButton: View {
    let title: String
    let systemImage: String
    let accent: Color
    let active: Bool
    let requireHold: Bool
    let action: () -> Void

    @State private var isPressing = false
    @State private var ringProgress: CGFloat = 0

    var body: some View {
        if requireHold {
            buttonLabel
                .onLongPressGesture(minimumDuration: 0.5, maximumDistance: 30, pressing: { pressing in
                    isPressing = pressing
                    if pressing {
                        withAnimation(.linear(duration: 0.5)) { ringProgress = 1 }
                    } else {
                        withAnimation(.easeOut(duration: 0.18)) { ringProgress = 0 }
                    }
                }, perform: {
                    UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                    action()
                    withAnimation(.easeOut(duration: 0.25)) { ringProgress = 0 }
                })
        } else {
            Button {
                UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                action()
            } label: {
                buttonLabel
            }
            .buttonStyle(.plain)
        }
    }

    private var buttonLabel: some View {
        VStack(spacing: 8) {
            ZStack {
                Circle()
                    .fill(active ? accent.opacity(0.18) : CockpitTheme.fill)
                    .frame(width: 58, height: 58)
                Circle()
                    .stroke(active ? accent.opacity(0.45) : CockpitTheme.stroke, lineWidth: 1.5)
                    .frame(width: 58, height: 58)
                if requireHold && ringProgress > 0 {
                    Circle()
                        .trim(from: 0, to: ringProgress)
                        .stroke(accent, style: StrokeStyle(lineWidth: 2.5, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                        .frame(width: 56, height: 56)
                }
                Image(systemName: systemImage)
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundColor(active ? accent : CockpitTheme.text)
            }
            .scaleEffect(isPressing ? 0.94 : 1.0)
            .animation(.easeOut(duration: 0.14), value: isPressing)

            Text(title)
                .font(.system(size: 12, weight: .medium))
                .foregroundColor(active ? accent : CockpitTheme.sub)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity)
        .contentShape(Rectangle())
    }
}

struct SecondaryControlButton: View {
    let title: String
    let systemImage: String
    let accent: Color
    let active: Bool
    let action: () -> Void

    var body: some View {
        Button(action: {
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
            action()
        }) {
            VStack(spacing: 7) {
                ZStack {
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .fill(active ? accent.opacity(0.18) : CockpitTheme.fill)
                        .frame(height: 48)
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .stroke(active ? accent.opacity(0.45) : CockpitTheme.stroke, lineWidth: 1)
                        .frame(height: 48)
                    Image(systemName: systemImage)
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundColor(active ? accent : CockpitTheme.text)
                }
                Text(title)
                    .font(.system(size: 12, weight: .medium))
                    .foregroundColor(active ? accent : CockpitTheme.sub)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.plain)
    }
}

struct RangeMeterBar: View {
    let fraction: Double
    let tint: Color

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule()
                    .fill(Color.white.opacity(0.10))
                if fraction > 0 {
                    Capsule()
                        .fill(tint)
                        .frame(width: max(geo.size.height, geo.size.width * min(1, max(0, fraction))))
                }
            }
        }
        .frame(height: 6)
    }
}

struct TyresTopDownView: View {
    let carTopIndex: Int
    let values: [String]
    let warns: [Bool]
    let accent: Color

    var body: some View {
        HStack(spacing: 12) {
            VStack(spacing: 54) {
                tyreCell(label: "左前", value: safeValue(0), warn: safeWarn(0))
                tyreCell(label: "左后", value: safeValue(2), warn: safeWarn(2))
            }
            .frame(maxWidth: .infinity)

            ZStack {
                if let img = UIImage(named: "car_top_\(carTopIndex)") ?? UIImage(named: "car_top_0") {
                    Image(uiImage: img)
                        .resizable()
                        .scaledToFit()
                        .frame(height: 168)
                } else {
                    RoundedRectangle(cornerRadius: 28, style: .continuous)
                        .stroke(CockpitTheme.stroke, lineWidth: 1.5)
                        .frame(width: 78, height: 158)
                }
            }

            VStack(spacing: 54) {
                tyreCell(label: "右前", value: safeValue(1), warn: safeWarn(1))
                tyreCell(label: "右后", value: safeValue(3), warn: safeWarn(3))
            }
            .frame(maxWidth: .infinity)
        }
        .padding(.vertical, 12)
        .padding(.horizontal, 8)
        .background(CockpitTheme.fill)
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
    }

    private func safeValue(_ idx: Int) -> String {
        idx < values.count ? values[idx] : ""
    }

    private func safeWarn(_ idx: Int) -> Bool {
        idx < warns.count ? warns[idx] : false
    }

    private func tyreCell(label: String, value: String, warn: Bool) -> some View {
        VStack(spacing: 2) {
            Text(value.isEmpty ? "—" : value)
                .font(.system(size: 21, weight: .bold, design: .rounded))
                .foregroundColor(warn ? CockpitTheme.warn : CockpitTheme.text)
            Text("\(label) kPa")
                .font(.system(size: 11, weight: .medium))
                .foregroundColor(warn ? CockpitTheme.warn : CockpitTheme.sub)
        }
    }
}

struct ToastOverlayModifier: ViewModifier {
    let message: String?

    func body(content: Content) -> some View {
        ZStack(alignment: .bottom) {
            content
            if let toast = message {
                Text(toast)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundColor(.white)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(Color(rgb: 0x222630).opacity(0.95))
                    .overlay(Capsule().stroke(Color.white.opacity(0.12), lineWidth: 1))
                    .clipShape(Capsule())
                    .shadow(color: .black.opacity(0.45), radius: 12, y: 6)
                    .padding(.horizontal, 20)
                    .padding(.bottom, 18)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .allowsHitTesting(false)
            }
        }
    }
}

extension View {
    func toastOverlay(_ message: String?) -> some View {
        modifier(ToastOverlayModifier(message: message))
    }
}

private final class WeakGeeTestProxy: NSObject, WKScriptMessageHandler {
    weak var target: WKScriptMessageHandler?
    init(_ target: WKScriptMessageHandler) { self.target = target }
    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        target?.userContentController(userContentController, didReceive: message)
    }
}

/// GeeTest V4 Captcha WebView for Lynk & Co SMS login.
struct GeeTestCaptchaSheet: View {
    let config: [String: Any]
    let onSuccess: (_ lot: String, _ output: String, _ pass: String, _ gen: String) -> Void
    let onCancel: () -> Void
    var onError: ((String) -> Void)? = nil

    var body: some View {
        NavigationView {
            VStack(spacing: 10) {
                Text("请完成下方安全滑块验证，结果仅发送至领克官方接口")
                    .font(.system(size: 12))
                    .foregroundColor(CockpitTheme.sub)
                    .padding(.top, 8)
                GeeTestWebView(config: config, onSuccess: onSuccess, onCancel: onCancel, onError: onError)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .padding(.horizontal, 12)
            }
            .background(CockpitTheme.bg.ignoresSafeArea())
            .navigationTitle("官方安全验证")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消", action: onCancel)
                }
            }
        }
        .navigationViewStyle(.stack)
    }
}

private struct GeeTestWebView: UIViewRepresentable {
    let config: [String: Any]
    let onSuccess: (_ lot: String, _ output: String, _ pass: String, _ gen: String) -> Void
    let onCancel: () -> Void
    let onError: ((String) -> Void)?

    func makeCoordinator() -> Coordinator {
        Coordinator(onSuccess: onSuccess, onCancel: onCancel, onError: onError)
    }

    func makeUIView(context: Context) -> WKWebView {
        let cfg = WKWebViewConfiguration()
        let shim = """
        window.JSInterface = {
            gt4Notify: function(v) {
                window.webkit.messageHandlers.gt4Notify.postMessage(typeof v === 'string' ? v : JSON.stringify(v));
            }
        };
        """
        cfg.userContentController.addUserScript(WKUserScript(source: shim, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        cfg.userContentController.add(WeakGeeTestProxy(context.coordinator), name: "gt4Notify")

        let web = WKWebView(frame: .zero, configuration: cfg)
        web.navigationDelegate = context.coordinator
        web.isOpaque = false
        web.backgroundColor = .black
        context.coordinator.webView = web

        func nonEmpty(_ key: String, fallback: String) -> String {
            if let s = config[key] as? String, !s.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                return s
            }
            return fallback
        }
        let path = nonEmpty("resourcePath", fallback: "https://captcha4.geely.com/www/gt4-index.html")
        let captchaId = nonEmpty("captchaId", fallback: "")
        let apiServer = nonEmpty("apiServer", fallback: "https://captcha4.geely.com")
        let staticServer = nonEmpty("staticServer", fallback: "https://captcha4.geely.com/www/js/")
        let payload: [String: Any] = [
            "captchaId": captchaId,
            "apiServers": [apiServer],
            "staticServers": [staticServer],
            "protocol": "https://"
        ]
        if let jsonData = try? JSONSerialization.data(withJSONObject: payload),
           let jsonStr = String(data: jsonData, encoding: .utf8),
           var comps = URLComponents(string: path) {
            comps.queryItems = [URLQueryItem(name: "data", value: jsonStr)]
            if let url = comps.url {
                web.load(URLRequest(url: url))
            }
        }
        return web
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        uiView.navigationDelegate = nil
        uiView.configuration.userContentController.removeScriptMessageHandler(forName: "gt4Notify")
    }

    final class Coordinator: NSObject, WKScriptMessageHandler, WKNavigationDelegate {
        weak var webView: WKWebView?
        let onSuccess: (String, String, String, String) -> Void
        let onCancel: () -> Void
        let onError: ((String) -> Void)?
        private var done = false

        init(onSuccess: @escaping (String, String, String, String) -> Void, onCancel: @escaping () -> Void, onError: ((String) -> Void)?) {
            self.onSuccess = onSuccess
            self.onCancel = onCancel
            self.onError = onError
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            guard !done else { return }
            done = true
            DispatchQueue.main.async {
                self.onError?("人机验证页面加载失败：\(error.localizedDescription)")
                self.onCancel()
            }
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            guard !done else { return }
            done = true
            DispatchQueue.main.async {
                self.onError?("人机验证加载异常：\(error.localizedDescription)")
                self.onCancel()
            }
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard !done else { return }
            let rawStr: String
            if let s = message.body as? String {
                rawStr = s
            } else if let dict = message.body as? [String: Any],
                      let d = try? JSONSerialization.data(withJSONObject: dict),
                      let s = String(data: d, encoding: .utf8) {
                rawStr = s
            } else {
                return
            }
            guard let data = rawStr.data(using: .utf8),
                  let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let type = obj["type"] as? String else { return }
            if type == "ready" {
                webView?.evaluateJavaScript("window.jsBridge&&window.jsBridge.callback('showBox')", completionHandler: nil)
            } else if type == "result", let res = obj["data"] as? [String: Any] {
                let lot = (res["lot_number"] as? String) ?? ""
                let out = (res["captcha_output"] as? String) ?? ""
                let pass = (res["pass_token"] as? String) ?? ""
                let gen = (res["gen_time"] as? String) ?? ""
                guard !lot.isEmpty, !out.isEmpty, !pass.isEmpty, !gen.isEmpty else { return }
                done = true
                DispatchQueue.main.async { self.onSuccess(lot, out, pass, gen) }
            } else if type == "close" || type == "error" {
                DispatchQueue.main.async { self.onCancel() }
            }
        }
    }
}
