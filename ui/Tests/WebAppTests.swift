import XCTest
import Network

final class WebAppTests: XCTestCase {
    let safari = XCUIApplication(bundleIdentifier: "com.apple.mobilesafari")
    let board = XCUIApplication(bundleIdentifier: "com.apple.springboard")
    var app: XCUIApplication!

    func mark(_ s: String) {
        let c = NWConnection(host: "127.0.0.1", port: 8123, using: .tcp), g = DispatchSemaphore(value: 0)
        c.start(queue: .global())
        let r = "POST /mark/\(s) HTTP/1.1\r\nHost: localhost\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        c.send(content: r.data(using: .utf8), completion: .contentProcessed { _ in g.signal() })
        _ = g.wait(timeout: .now() + 5); usleep(300_000); c.cancel()
        print("MARK \(s)")
    }
    func lockButton() { XCUIDevice.shared.perform(NSSelectorFromString("pressLockButton")) }
    func tap(_ q: XCUIApplication, _ label: String, _ t: TimeInterval = 8) -> Bool {
        let e = q.descendants(matching: .any).matching(NSPredicate(format: "label ==[c] %@ OR identifier == %@", label, label)).firstMatch
        guard e.waitForExistence(timeout: t) else { print("MISSING \(label)"); return false }
        if e.isHittable { e.tap() } else { e.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap() }
        return true
    }
    func play(_ label: String) { XCTAssertTrue(tap(app, label, 15)); sleep(6) }
    func locked(_ name: String, _ secs: UInt32) {
        mark("lock-\(name)"); lockButton(); sleep(secs)
        mark("wake-\(name)"); XCUIDevice.shared.press(.home); sleep(4); mark("shot-\(name)"); sleep(3)
        if name == "plain" { _ = tap(board, "Next Track", 3) || tap(board, "next track", 1); sleep(5); mark("shot-\(name)-after-next"); sleep(2)
            print("LOCKSCREEN TREE\n" + String(board.debugDescription.prefix(14000))) }
        mark("unlock-\(name)"); XCUIDevice.shared.press(.home); sleep(2); app.activate(); sleep(4)
        mark("unlocked-\(name)")
    }
    func away(_ name: String, _ secs: UInt32) {
        mark("away-\(name)"); XCUIDevice.shared.press(.home); sleep(secs); app.activate(); sleep(3); mark("back-\(name)")
    }
    func install() -> Bool {
        safari.activate(); sleep(5)
        for b in ["Continue", "Not Now", "Close"] { _ = tap(safari, b, 2) }
        safari.open(URL(string: "http://localhost:8123/")!); sleep(8); mark("shot-safari"); sleep(2)
        let any = { (q: XCUIApplication, f: String) in q.descendants(matching: .any).matching(NSPredicate(format: f)).firstMatch }
        let share = any(safari, "identifier == 'ShareButton' OR label == 'Share'")
        for k in 0..<4 where !share.exists {
            let more = safari.buttons["MoreMenuButton"]
            if more.exists { k == 2 ? more.press(forDuration: 1.0) : more.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap() }
            _ = share.waitForExistence(timeout: 5); mark("shot-menu\(k)"); sleep(2)
        }
        guard share.exists else { print("NOSHARE\n" + safari.debugDescription); return false }
        share.tap(); sleep(3); mark("shot-share"); sleep(2)
        let add = any(safari, "label CONTAINS[c] 'Add to Home Screen'")
        for _ in 0..<6 where !(add.exists && add.isHittable) {
            let more = any(safari, "label == 'View More' OR label == 'More'")
            if more.exists && more.isHittable { more.tap() } else { safari.swipeUp() }; sleep(1) }
        guard add.exists else { print("NOADD\n" + safari.debugDescription); return false }
        add.tap(); sleep(4); mark("shot-add"); print("ADDSHEET\n" + safari.debugDescription); sleep(2)
        let ok = any(safari, "label == 'Add' AND elementType == 9")
        guard ok.waitForExistence(timeout: 5) else { print("NOBTN"); return false }
        ok.tap(); sleep(8); mark("shot-added"); sleep(2)
        XCUIDevice.shared.press(.home); sleep(3); XCUIDevice.shared.press(.home); sleep(2)
        let icon = board.icons.matching(NSPredicate(format: "label BEGINSWITH 'Dreamin'")).firstMatch
        for k in 0..<5 { if icon.waitForExistence(timeout: 3) && icon.isHittable { break }; mark("shot-page\(k)"); sleep(2); board.swipeLeft(); sleep(1) }
        guard icon.exists else { print("NOICON\n" + board.debugDescription); return false }
        icon.tap(); sleep(8); mark("shot-home-app"); sleep(2); return true
    }
    func testWebApp() {
        mark("test-started")
        continueAfterFailure = true; safari.launchArguments = []
        if install() {
            mark("installed")
            app = XCUIApplication(bundleIdentifier: "com.apple.webapp")
            if app.state != .runningForeground { print("webapp state \(app.state.rawValue)") }
        } else { mark("install-FAILED"); app = safari; safari.activate(); sleep(3) }
        mark("shot-app"); sleep(3)
        switch ProcessInfo.processInfo.environment["CASE"] ?? "plain" {
        case "idle": play("Timer only"); locked("idle", 45)
        case "fx": play("Play effects"); locked("fx", 50); away("fx", 45)
        case "swap": play("Play swap"); locked("swap", 60)
        case "saved": XCTAssertTrue(tap(app, "Save songs", 15)); sleep(5); mark("server-down"); play("Play saved"); locked("saved", 80); mark("server-up")
        default: play("Play plain"); mark("shot-playing"); sleep(3); locked("plain", 80); away("plain", 45)
        }
        _ = tap(app, "Stop all"); mark("done"); sleep(2)
    }
}
