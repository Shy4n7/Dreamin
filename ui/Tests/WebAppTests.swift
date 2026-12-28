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
        safari.launch(); sleep(3)
        for b in ["Continue", "Not Now", "Close"] { _ = tap(safari, b, 1) }
        safari.open(URL(string: "http://localhost:8123/")!); sleep(8); mark("shot-safari"); sleep(2)
        if !safari.buttons["ShareButton"].exists && !safari.buttons["Share"].exists {
            _ = tap(safari, "MoreMenuButton", 2) || tap(safari, "More", 2) || tap(safari, "Page Menu", 2); sleep(2) }
        guard tap(safari, "ShareButton", 3) || tap(safari, "Share", 3) else { print(safari.debugDescription); return false }
        sleep(3)
        let add = safari.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] 'Add to Home Screen'")).firstMatch
        for _ in 0..<6 where !(add.exists && add.isHittable) {
            if safari.buttons["View More"].exists { safari.buttons["View More"].tap() } else { safari.swipeUp() }; sleep(1) }
        guard add.exists else { print(safari.debugDescription); return false }
        add.tap(); sleep(4); mark("shot-add"); sleep(2)
        guard tap(safari, "Add", 5) || tap(board, "Add", 3) else { print(safari.debugDescription); return false }
        sleep(4); XCUIDevice.shared.press(.home); sleep(2)
        let icon = board.icons["DreaminTest"]
        for _ in 0..<4 where !(icon.exists && icon.isHittable) { board.swipeLeft(); sleep(1) }
        guard icon.exists else { print(board.debugDescription); return false }
        icon.tap(); sleep(6); return true
    }
    func testWebApp() {
        mark("test-started")
        continueAfterFailure = true
        if install() {
            mark("installed")
            app = XCUIApplication(bundleIdentifier: "com.apple.webapp")
            if app.state != .runningForeground { print("webapp state \(app.state.rawValue)") }
        } else { mark("install-FAILED"); app = safari; safari.activate(); sleep(3) }
        mark("shot-app"); sleep(3)
        switch ProcessInfo.processInfo.environment["CASE"] ?? "plain" {
        case "idle": play("Timer only"); locked("idle", 45)
        case "fx": play("Play effects"); locked("fx", 50); away("fx", 45)
        case "saved": XCTAssertTrue(tap(app, "Save songs", 15)); sleep(5); mark("server-down"); play("Play saved"); locked("saved", 80); mark("server-up")
        default: play("Play plain"); mark("shot-playing"); sleep(3); locked("plain", 80); away("plain", 45)
        }
        _ = tap(app, "Stop all"); mark("done"); sleep(2)
    }
}
