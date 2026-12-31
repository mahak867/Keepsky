import SwiftUI

/// The flight map seen through a window in the weather at the airport: rain runs down the glass the way the phone leans
/// and a finger wipes it off, snow drifts past, fog mists it. The map underneath keeps every touch.
struct MapWeatherPane: View {
    var weather: MapWeather
    var pane: SkyRainPane
    var still: Bool

    var body: some View {
        Group {
            switch weather.kind {
            case .rain: SkyRainGlass(rain: weather.amount, still: still, pane: pane)
            case .snow: SnowPane(amount: weather.amount, still: still)
            case .fog:
                LinearGradient(colors: [.white.opacity(0.34), .white.opacity(0.16), .white.opacity(0.38)], startPoint: .top, endPoint: .bottom)
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

private struct SnowPane: View {
    var amount: Double
    var still: Bool

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30, paused: still)) { t in
            Canvas { g, size in
                let s = t.date.timeIntervalSinceReferenceDate, n = Int(70 + 170 * amount)
                g.fill(Path(CGRect(origin: .zero, size: size)), with: .color(.white.opacity(0.1 * amount)))
                for i in 0..<n {
                    // Each flake's own numbers come from its place in the list, so nothing has to be kept.
                    let a = part(i, 12.9898), b = part(i, 78.233), c = part(i, 37.719), near = 0.35 + 0.65 * c
                    let y = (b + s * 0.055 * (0.5 + near)).truncatingRemainder(dividingBy: 1), x = a + sin(s * (0.4 + b) + a * 40) * 0.018
                    let r = 1 + 2.6 * near * near
                    g.fill(Path(ellipseIn: CGRect(x: x * size.width - r, y: y * (size.height + 12) - 6 - r, width: r * 2, height: r * 2)), with: .color(.white.opacity(0.4 + 0.5 * near)))
                }
            }
        }
    }

    private func part(_ i: Int, _ k: Double) -> Double { let v = sin(Double(i + 1) * k) * 43_758.5453; return v - v.rounded(.down) }
}

/// What the weather is, where and how fresh, with a button that takes it off the map.
struct MapWeatherChip: View {
    var weather: MapWeather
    var now: Date
    @Binding var hidden: Bool

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: icon).font(.body.weight(.medium)).symbolRenderingMode(.hierarchical).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 1) {
                Text(weather.words).font(.footnote.weight(.semibold))
                if weather.sample {
                    Text("Sample").font(.caption2).foregroundStyle(.secondary)
                } else if let t = weather.observed {
                    Text("Reported \(Fmt.agoText(max(60, now.timeIntervalSince(t))))").font(.caption2).foregroundStyle(.secondary)
                }
            }
            .accessibilityElement(children: .combine)
            Button { hidden.toggle() } label: {
                Image(systemName: hidden ? "eye" : "eye.slash").font(.footnote.weight(.semibold)).frame(width: 44, height: 44).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(hidden ? String(localized: "Show the weather on the map") : String(localized: "Take the weather off the map"))
        }
        .padding(.leading, 14)
        .keepskyGlass(in: Capsule())
    }

    private var icon: String {
        switch weather.kind { case .rain: "cloud.rain"; case .snow: "cloud.snow"; case .fog: "cloud.fog" }
    }
}

/// The flight's own type as a small solid model seen from above, turned along its track, lit by the sun where it is and
/// with its shadow on the map below. Nothing when the type has no model: the caller keeps the plain symbol.
struct MapPlanePicture: View {
    var model: String
    var accent: UIColor
    /// Clockwise from the top of the screen.
    var turn: Double
    var altitudeFt: Double?
    /// Degrees the sun is up where the plane is.
    var sunUp: Double
    var estimated: Bool
    var side: CGFloat = 104

    private var lift: Double { min(1, max(0, (altitudeFt ?? 0) / 40_000)) }

    var body: some View {
        // Steps of 3 degrees: near enough to the track that nobody sees them, and few enough to keep.
        let step = Int((turn / 3).rounded()) * 3, light = sunUp > 8 ? 2 : sunUp > -4 ? 1 : 0
        ZStack {
            if let shape = SkyPlanePictures.shadow(model) {
                Image(uiImage: shape.picture).resizable().frame(width: side * shape.scale, height: side * shape.scale)
                    .rotationEffect(.degrees(Double(step) + 90))
                    .blur(radius: 1 + 2.5 * lift).opacity((light == 0 ? 0.25 : 0.5) - 0.15 * lift)
                    .offset(x: 4 + 12 * lift, y: 7 + 20 * lift)
            }
            if let p = SkyPlanePictures.above(model, accent: accent, turn: ((step % 360) + 360) % 360, light: light) {
                Image(uiImage: p).resizable().frame(width: side, height: side).saturation(estimated ? 0.35 : 1).opacity(estimated ? 0.85 : 1)
            }
        }
        .frame(width: 60, height: 60)
        .accessibilityHidden(true)
    }
}
