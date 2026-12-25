import Foundation
import SwiftUI
import WebKit

final class Car3DController: ObservableObject {
    @Published var isReady: Bool = false

    weak var webView: WKWebView?
    var paint: String = "极光绿"
    var plateText: String = ""
    var plateColor: String = "blue"
    var introMode: String = "drive"

    private var introPlayed: Bool = false
    private var locked: Bool = true
    private var engine: Bool = false
    private var trunkOpen: Bool = false
    private var winState: Int = 0
    private var charging: Bool = false
    private var lowWarn: Bool = false
    private var parts: [String: Any] = [:]

    func onBridgeReady() {
        guard !isReady else { return }
        isReady = true
        applyPaint()
        applyPlate()
        sync(instant: true)
        if !introPlayed {
            introPlayed = true
            eval("Car.intro(\(jsQuote(introMode)))")
        }
    }

    func setPaint(_ name: String) {
        paint = name
        applyPaint()
    }

    func setPlate(_ text: String, color: String) {
        plateText = text
        plateColor = color == "green" ? "green" : "blue"
        applyPlate()
    }

    func playIntro(_ mode: String) {
        introMode = mode == "orbit" ? "orbit" : "drive"
        eval("Car.intro(\(jsQuote(introMode)))")
    }

    func playLock(_ isLock: Bool) {
        locked = isLock
        eval(isLock ? "Car.lock()" : "Car.unlock()")
    }

    func playFind() {
        eval("Car.find()")
    }

    func update(status: VehicleStatus, animateLock: Bool) {
        let wasLocked = locked
        if status.hasDoorLockStatus { locked = status.allDoorsLocked }
        engine = status.engineStatus == "engine_running"
        trunkOpen = status.trunkOpen
        winState = status.winState >= 0 ? status.winState : (status.sunroofOpen ? 2 : 0)
        charging = status.charging || status.plugged
        let issueKeys = Set(status.issues.map(\.0))
        lowWarn = issueKeys.contains("batt") || issueKeys.contains("fuel")
        let windows = status.winPos.map { $0 < 0 ? 0.0 : Double(max(0, min(100, $0))) / 100.0 }
        parts = [
            "d": status.doorOpen,
            "w": windows,
            "t": status.trunkOpen,
            "h": status.hoodOpen,
            "r": status.sunroofOpen
        ]
        if animateLock && isReady && status.hasDoorLockStatus && wasLocked != locked {
            eval(locked ? "Car.lock()" : "Car.unlock()")
        }
        sync(instant: false)
    }

    private func applyPaint() {
        eval("Car.paint(\(jsQuote(paint)))")
    }

    private func applyPlate() {
        eval("Car.plate(\(jsQuote(plateText)),\(jsQuote(plateColor)))")
    }

    private func sync(instant: Bool) {
        guard isReady else { return }
        let state: [String: Any] = [
            "locked": locked,
            "win": winState,
            "trunk": trunkOpen,
            "engine": engine,
            "dark": true,
            "charge": charging,
            "warn": lowWarn,
            "open": parts
        ]
        if let data = try? JSONSerialization.data(withJSONObject: state),
           let json = String(data: data, encoding: .utf8) {
            eval("Car.set(\(json),\(instant ? "true" : "false"))")
        }
    }

    private func eval(_ expr: String) {
        guard isReady, let web = webView else { return }
        DispatchQueue.main.async {
            web.evaluateJavaScript("window.Car&&\(expr)", completionHandler: nil)
        }
    }

    private func jsQuote(_ s: String) -> String {
        if let data = try? JSONSerialization.data(withJSONObject: [s]),
           let arr = String(data: data, encoding: .utf8),
           arr.count >= 2 {
            return String(arr.dropFirst().dropLast())
        }
        return "\"\""
    }
}

private final class HeroSchemeHandler: NSObject, WKURLSchemeHandler {
    private let rootURL: URL?
    private var stoppedTasks = Set<ObjectIdentifier>()

    override init() {
        self.rootURL = Bundle.main.resourceURL?.appendingPathComponent("hero3d", isDirectory: true).standardizedFileURL
        super.init()
    }

    func webView(_ webView: WKWebView, start urlSchemeTask: WKURLSchemeTask) {
        let taskId = ObjectIdentifier(urlSchemeTask as AnyObject)
        guard !stoppedTasks.contains(taskId) else {
            stoppedTasks.remove(taskId)
            return
        }
        guard let url = urlSchemeTask.request.url,
              let root = rootURL else {
            urlSchemeTask.didFailWithError(NSError(domain: "Hero3D", code: 404))
            return
        }
        let relPath = url.path.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        guard !relPath.isEmpty, !relPath.contains("..") else {
            sendEmpty(task: urlSchemeTask, url: url, status: 403)
            return
        }
        let fileURL = root.appendingPathComponent(relPath).standardizedFileURL
        let rootPrefix = root.path.hasSuffix("/") ? root.path : root.path + "/"
        guard fileURL.path.hasPrefix(rootPrefix),
              let data = try? Data(contentsOf: fileURL) else {
            sendEmpty(task: urlSchemeTask, url: url, status: 404)
            return
        }
        guard !stoppedTasks.contains(taskId) else {
            stoppedTasks.remove(taskId)
            return
        }
        let headers: [String: String] = [
            "Content-Type": mime(for: relPath),
            "Content-Length": String(data.count),
            "Access-Control-Allow-Origin": "*",
            "Cache-Control": "max-age=3600"
        ]
        if let resp = HTTPURLResponse(url: url, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: headers) {
            urlSchemeTask.didReceive(resp)
            urlSchemeTask.didReceive(data)
            urlSchemeTask.didFinish()
        }
    }

    func webView(_ webView: WKWebView, stop urlSchemeTask: WKURLSchemeTask) {
        stoppedTasks.insert(ObjectIdentifier(urlSchemeTask as AnyObject))
    }

    private func sendEmpty(task: WKURLSchemeTask, url: URL, status: Int) {
        if let resp = HTTPURLResponse(url: url, statusCode: status, httpVersion: "HTTP/1.1", headerFields: ["Content-Type": "text/plain"]) {
            task.didReceive(resp)
            task.didFinish()
        }
    }

    private func mime(for path: String) -> String {
        let lower = path.lowercased()
        if lower.hasSuffix(".html") { return "text/html; charset=utf-8" }
        if lower.hasSuffix(".js") { return "text/javascript; charset=utf-8" }
        if lower.hasSuffix(".json") { return "application/json; charset=utf-8" }
        if lower.hasSuffix(".png") { return "image/png" }
        if lower.hasSuffix(".jpg") || lower.hasSuffix(".jpeg") { return "image/jpeg" }
        if lower.hasSuffix(".glb") { return "model/gltf-binary" }
        return "application/octet-stream"
    }
}

private final class WeakMessageProxy: NSObject, WKScriptMessageHandler {
    weak var target: WKScriptMessageHandler?
    init(_ target: WKScriptMessageHandler) { self.target = target }
    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        target?.userContentController(userContentController, didReceive: message)
    }
}

struct Car3DWebView: UIViewRepresentable {
    @ObservedObject var controller: Car3DController

    func makeCoordinator() -> Coordinator {
        Coordinator(controller: controller)
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.setURLSchemeHandler(HeroSchemeHandler(), forURLScheme: "link06hero")
        config.allowsInlineMediaPlayback = true

        let bridgeScript = """
        window.HeroHost = {
            ready: function(p) {
                try { window.webkit.messageHandlers.heroHost.postMessage({event:'ready', data: String(p || '[]')}); } catch(e) {}
            },
            failed: function(m) {
                try { window.webkit.messageHandlers.heroHost.postMessage({event:'failed', data: String(m || '')}); } catch(e) {}
            }
        };
        document.addEventListener('touchmove', function(e) {
            if (e.cancelable) { e.preventDefault(); }
        }, { passive: false });
        """
        config.userContentController.addUserScript(WKUserScript(source: bridgeScript, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        config.userContentController.add(WeakMessageProxy(context.coordinator), name: "heroHost")

        let web = WKWebView(frame: .zero, configuration: config)
        web.isOpaque = false
        web.backgroundColor = .clear
        web.scrollView.backgroundColor = .clear
        web.scrollView.isScrollEnabled = false
        web.scrollView.bounces = false
        web.scrollView.contentInsetAdjustmentBehavior = .never
        let panGuard = UIPanGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.handlePanGuard(_:)))
        panGuard.cancelsTouchesInView = false
        panGuard.delaysTouchesBegan = false
        panGuard.delaysTouchesEnded = false
        panGuard.maximumNumberOfTouches = 2
        panGuard.delegate = context.coordinator
        web.addGestureRecognizer(panGuard)
        context.coordinator.webView = web
        context.coordinator.panGuard = panGuard
        controller.isReady = false
        controller.webView = web

        var comps = URLComponents()
        comps.scheme = "link06hero"
        comps.host = "car"
        comps.path = "/car.html"
        comps.queryItems = [
            URLQueryItem(name: "a", value: "38"),
            URLQueryItem(name: "e", value: "9"),
            URLQueryItem(name: "drive", value: "0"),
            URLQueryItem(name: "nointro", value: "1"),
            URLQueryItem(name: "model", value: "relive"),
            URLQueryItem(name: "paint", value: controller.paint),
            URLQueryItem(name: "np", value: "1"),
            URLQueryItem(name: "plate", value: controller.plateText),
            URLQueryItem(name: "plc", value: controller.plateColor),
            URLQueryItem(name: "doorAnim", value: "1")
        ]
        if let url = comps.url {
            web.load(URLRequest(url: url))
        }
        return web
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        uiView.configuration.userContentController.removeScriptMessageHandler(forName: "heroHost")
    }

    final class Coordinator: NSObject, WKScriptMessageHandler, UIGestureRecognizerDelegate {
        let controller: Car3DController
        weak var webView: WKWebView?
        weak var panGuard: UIPanGestureRecognizer?
        init(controller: Car3DController) { self.controller = controller }

        @objc func handlePanGuard(_ gesture: UIPanGestureRecognizer) {
            // Claims pan gesture ownership over ancestor UIScrollView without cancelling WebKit touches.
        }

        private func isExternalScrollGesture(_ other: UIGestureRecognizer) -> Bool {
            guard let web = webView, let otherView = other.view else { return false }
            if otherView === web || otherView.isDescendant(of: web) { return false }
            if let scroll = otherView as? UIScrollView, other === scroll.panGestureRecognizer {
                return true
            }
            return other is UIPanGestureRecognizer
        }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer) -> Bool {
            guard gestureRecognizer === panGuard else { return false }
            return !isExternalScrollGesture(otherGestureRecognizer)
        }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldBeRequiredToFailBy otherGestureRecognizer: UIGestureRecognizer) -> Bool {
            guard gestureRecognizer === panGuard else { return false }
            return isExternalScrollGesture(otherGestureRecognizer)
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let body = message.body as? [String: Any],
                  let event = body["event"] as? String else { return }
            if event == "ready" {
                DispatchQueue.main.async {
                    self.controller.onBridgeReady()
                }
            }
        }
    }
}
