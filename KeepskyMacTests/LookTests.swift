import XCTest
import SceneKit
import SwiftUI
@testable import KeepskyMac

/// The window seat look on the Mac: its pictures and models came along, and a page draws. Each picture is also kept
/// as mac-*.jpg in the temporary folder, for .github/workflows/ios-tests.yml to print.
@MainActor final class LookTests: XCTestCase {
    private func flight(from now: Date) -> Flight {
        var f = WidgetSample.today(now: now)[1]
        f.aircraft = AircraftInfo(registration: "N734CT", model: "Boeing 787-9", typeCode: "B789")
        f.seat = "31K"
        return f
    }

    private func show(_ name: String, _ image: CGImage?) throws {
        let rep = NSBitmapImageRep(cgImage: try XCTUnwrap(image, name))
        let data = try XCTUnwrap(rep.representation(using: .jpeg, properties: [.compressionFactor: 0.8]))
        try data.write(to: FileManager.default.temporaryDirectory.appendingPathComponent("\(name).jpg"))
        XCTAssertGreaterThan(data.count, 8_000, "\(name) looks empty")
    }

    private func draw(_ view: some View, _ size: CGSize, dark: Bool) async throws -> CGImage? {
        let window = NSWindow(contentRect: CGRect(origin: .zero, size: size), styleMask: [.borderless], backing: .buffered, defer: false)
        window.appearance = NSAppearance(named: dark ? .darkAqua : .aqua)
        let host = NSHostingView(rootView: view.frame(width: size.width, height: size.height).background(Color(nsColor: .windowBackgroundColor)))
        host.frame = CGRect(origin: .zero, size: size)
        window.contentView = host
        window.orderFrontRegardless()
        defer { window.orderOut(nil) }
        try await Task.sleep(nanoseconds: 1_500_000_000)
        let rep = try XCTUnwrap(host.bitmapImageRepForCachingDisplay(in: host.bounds))
        host.cacheDisplay(in: host.bounds, to: rep)
        return rep.cgImage
    }

    func testAFlightPageDraws() async throws {
        let now = Date(timeIntervalSince1970: 1_798_300_000), f = flight(from: now.addingTimeInterval(-9 * 3600))
        for dark in [false, true] {
            try show("mac-flight-\(dark ? "dark" : "light")", try await draw(MacFlightDetail(flight: f, now: now, isLocal: true), CGSize(width: 680, height: 820), dark: dark))
        }
    }

    /// The whole window in black, with the list beside an open flight. The glass of the list is drawn by the window
    /// server, which a drawing of the view leaves blank, so the window stays up until the workflow has photographed the
    /// screen (it takes the picture when "mac-hold" appears, and removes it). Without it, the test goes on after a while.
    func testTheWindowDraws() async throws {
        let store = MacStore(), flights = WidgetSample.today(now: Date())
        for f in flights { store.add(f) }
        defer { for f in flights { store.removeLocal(f.id) } }
        store.selectedID = flights[1].id
        try show("mac-settings", try await draw(MacSettingsView().environmentObject(store).macLook(), CGSize(width: 480, height: 620), dark: true))
        let window = NSWindow(contentRect: CGRect(x: 40, y: 60, width: 1040, height: 700), styleMask: [.titled, .closable, .miniaturizable, .resizable, .fullSizeContentView], backing: .buffered, defer: false)
        window.title = "Keepsky"
        window.isReleasedWhenClosed = false
        window.contentView = NSHostingView(rootView: MainWindowView().environmentObject(store).macLook())
        window.level = .floating
        window.makeKeyAndOrderFront(nil)
        NSApplication.shared.activate()
        defer { window.close() }
        try await Task.sleep(nanoseconds: 3_000_000_000)
        XCTAssertEqual(window.contentView?.effectiveAppearance.bestMatch(from: [.aqua, .darkAqua]), .darkAqua, "Black is the look nobody has to pick")
        let hold = FileManager.default.temporaryDirectory.appendingPathComponent("mac-hold")
        try Data().write(to: hold)
        for _ in 0..<20 where FileManager.default.fileExists(atPath: hold.path) { try await Task.sleep(nanoseconds: 500_000_000) }
        try? FileManager.default.removeItem(at: hold)
    }

    func testThePassDraws() async throws {
        let now = Date(timeIntervalSince1970: 1_798_300_000)
        var done = flight(from: now.addingTimeInterval(-30 * 3600)); done.arrival.actual = done.arrival.scheduled
        let facts = PassFacts(done, at: now)
        XCTAssertNotNil(facts.stamp)
        XCTAssertFalse(facts.spoken.contains("31K"))
        try show("mac-pass", try await draw(KeepsakePassPage(flight: done), CGSize(width: 440, height: 640), dark: false))
        XCTAssertGreaterThan(try PassFile(facts: facts).png().count, 30_000)
    }

    func testThePlaneDraws() throws {
        XCTAssertNil(PlaneModel.file(for: "C172"))
        for type in ["B789", "A21N", "A321", "B739", "A359", "B77W", "B38M", "E75L"] { XCTAssertNotNil(PlaneModel.file(for: type), type) }
        let device = try XCTUnwrap(MTLCreateSystemDefaultDevice())
        for dark in [false, true] {
            let stage = try XCTUnwrap(PlaneScene(file: try XCTUnwrap(PlaneModel.file(for: "B789")), tail: PlaneModel.tail("YY"), dark: dark))
            let r = SCNRenderer(device: device, options: nil)
            r.scene = stage.scene; r.pointOfView = stage.camera
            for (side, l, w) in [("left", 0.7, 0.05), ("right", 0.1, 0.6)] {
                try show("mac-above-\(side)-\(dark ? "dark" : "light")", PlaneAbove.picture(file: try XCTUnwrap(PlaneModel.file(for: "B789")), tail: PlaneModel.tail("YY"), dark: dark, left: l, right: w, size: CGSize(width: 330, height: 176), scale: 2))
            }
            let image = r.snapshot(atTime: 0, with: CGSize(width: 800, height: 500), antialiasingMode: .multisampling4X)
            try show("mac-plane-\(dark ? "dark" : "light")", image.cgImage(forProposedRect: nil, context: nil, hints: nil))
        }
    }
}
