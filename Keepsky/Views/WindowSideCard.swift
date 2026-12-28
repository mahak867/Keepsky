import SwiftUI

/// Which side of the cabin gets the sun, and when it rises or sets, so you can pick a seat for the view or the shade.
struct WindowSideCard: View {
    var flight: Flight

    static func headline(_ p: SunSide.Plan) -> String {
        if p.sunnyMinutes == 0 { return String(localized: "The sun is down for the whole flight") }
        switch p.mainSide {
        case .some(.left): return String(localized: "Sun mostly on the left side")
        case .some(.right): return String(localized: "Sun mostly on the right side")
        case .none:
            if p.leftMinutes + p.rightMinutes < 20 { return String(localized: "The sun stays mostly ahead of or behind the plane") }
            return String(localized: "Sun on both sides")
        }
    }

    static func eventText(_ e: SunSide.Event, takeoff: Date) -> String {
        let after = Fmt.duration(max(0, e.at.timeIntervalSince(takeoff)))
        switch (e.kind, e.side) {
        case (.sunrise, .some(.left)): return String(localized: "Sunrise about \(after) after takeoff, on the left")
        case (.sunrise, .some(.right)): return String(localized: "Sunrise about \(after) after takeoff, on the right")
        case (.sunrise, .none): return String(localized: "Sunrise about \(after) after takeoff")
        case (.sunset, .some(.left)): return String(localized: "Sunset about \(after) after takeoff, on the left")
        case (.sunset, .some(.right)): return String(localized: "Sunset about \(after) after takeoff, on the right")
        case (.sunset, .none): return String(localized: "Sunset about \(after) after takeoff")
        }
    }

    /// What your seat means for the sun, or nil when there's nothing useful to say (no seat, not a window, or the sun
    /// is down all flight, when a highlighted seat line would suggest the side matters).
    static func seatText(_ f: Flight, plan p: SunSide.Plan) -> String? {
        guard p.sunnyMinutes > 0, let seat = f.seat, !seat.isEmpty else { return nil }
        let wide = SunSide.isWidebody(f)
        guard SunSide.isWindow(seat, widebody: wide), let side = SunSide.seatSide(seat, widebody: wide) else { return nil }
        guard let main = p.mainSide else {
            return side == .left ? String(localized: "Seat \(seat) is a window on the left.") : String(localized: "Seat \(seat) is a window on the right.")
        }
        if side == main {
            return side == .left ? String(localized: "Seat \(seat) is a window on the left, the sunny side. Keep the blind handy.")
                                 : String(localized: "Seat \(seat) is a window on the right, the sunny side. Keep the blind handy.")
        }
        return side == .left ? String(localized: "Seat \(seat) is a window on the left, the shady side.")
                             : String(localized: "Seat \(seat) is a window on the right, the shady side.")
    }

    var body: some View {
        let f = flight
        let plan = SunSide.plan(for: f)
        let takeoff = FlightClock.takeoff(f)
        DetailCard(title: String(localized: "Window side"), systemImage: "sun.max") {
            Text(Self.headline(plan)).font(.headline)
            if plan.sunnyMinutes > 0 {
                SunnyPlane(flight: f, plan: plan)
                AdaptiveRow {
                    KeyValue(key: String(localized: "Sun on the left (A seats)"), value: Fmt.duration(Double(plan.leftMinutes) * 60), mono: true,
                             spoken: Fmt.spokenDuration(Double(plan.leftMinutes) * 60))
                    KeyValue(key: String(localized: "Sun on the right"), value: Fmt.duration(Double(plan.rightMinutes) * 60), mono: true,
                             spoken: Fmt.spokenDuration(Double(plan.rightMinutes) * 60))
                }
            }
            ForEach(Array(plan.events.prefix(3).enumerated()), id: \.offset) { _, e in
                Label(Self.eventText(e, takeoff: takeoff), systemImage: e.kind == .sunrise ? "sunrise" : "sunset")
                    .font(.subheadline)
            }
            if let s = Self.seatText(f, plan: plan) {
                Text(s).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.route)
            }
            Text("Worked out from the great-circle route and the sun's position. The real route can differ a little.")
                .font(.caption2).foregroundStyle(Theme.muted)
        }
    }
}

/// The flight's own plane from above, with sunlight coming in on each side as strong as its share of the flight. A flat
/// plane stands in until the model has been drawn, and stays when there is none of this type.
private struct SunnyPlane: View {
    var flight: Flight
    var plan: SunSide.Plan
    @State private var picture: CGImage?
    @State private var near = false
    @Environment(\.colorScheme) private var scheme
    @Environment(\.displayScale) private var displayScale
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let dark = scheme == .dark, whole = Double(max(1, plan.sunnyMinutes)), left = Double(plan.leftMinutes) / whole, right = Double(plan.rightMinutes) / whole
        GeometryReader { g in
            let y = g.frame(in: .global).minY
            ZStack {
                Color(cgColor: PlaneAbove.ground(dark: dark))
                if let picture {
                    Image(decorative: picture, scale: displayScale).resizable().transition(.opacity)
                } else {
                    Image(systemName: "airplane").font(.system(size: 64)).rotationEffect(.degrees(-90)).foregroundStyle(Theme.ink)
                }
                HStack(spacing: 0) {
                    glow(.leading, left)
                    glow(.trailing, right)
                }
                .blendMode(dark ? .plusLighter : .multiply)
            }
            .frame(width: g.size.width, height: g.size.height)
            // Drawn once the card comes near the screen.
            .onAppear { near = near || y < Self.reach }
            .onChange(of: y < Self.reach) { _, close in near = near || close }
            .task(id: Key(near: near, dark: dark, width: g.size.width, left: left, right: right)) {
                guard near, let file = PlaneModel.file(for: flight.aircraft?.typeCode) else { return }
                await Task.yield()
                let drawn = PlaneAbove.picture(file: file, tail: PlaneModel.tail(flight.airlineIATA), dark: dark, left: left, right: right, size: g.size, scale: displayScale)
                withAnimation(reduceMotion ? nil : .easeOut(duration: 0.45)) { picture = drawn }
            }
        }
        .frame(height: 176)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .accessibilityHidden(true)
    }

    private struct Key: Hashable { var near: Bool; var dark: Bool; var width: CGFloat; var left: Double; var right: Double }
    private static let reach: CGFloat = 1300

    private func glow(_ edge: UnitPoint, _ share: Double) -> some View {
        // Light adds to a dark card and warms a light one.
        let colour = scheme == .dark ? WindowColour.hex(0xFFB45A).opacity(0.5 * share) : WindowColour.hex(0xFFC87A).opacity(0.75 * share)
        return LinearGradient(colors: [colour, colour.opacity(0)], startPoint: edge, endPoint: edge == .leading ? .trailing : .leading)
    }
}
