import CoreGraphics
import Foundation
import ImageIO

// The lights of real towns at night, for the ground of the Sky view. How much light there is and where comes from NASA's
// night pictures (Black Marble, about 2 km a pixel), packed by tools/sky/night_lights.py. The single lamps inside a town
// are made up: they follow main roads and streets, always the same ones for the same place. Pure maths, off the main
// thread. Credits: docs/DATA-SOURCES.md.

/// The night pictures of the whole Earth in one file. Only the ones that are asked for get decoded.
struct NightLightPack {
    static let across = 32, down = 16
    /// Pixels a picture adds, the repeat of its neighbours on every side, and pixels to a degree.
    static let useful = 675.0, edge = 2.0, perDegree = 60.0
    private static let wide = 679

    private let data: Data
    private var pictures: [Int: [UInt8]] = [:]

    init?(url: URL? = Bundle.main.url(forResource: "night-lights", withExtension: "pack")) {
        guard let url, let d = try? Data(contentsOf: url, options: .mappedIfSafe) else { return nil }
        guard d.count > 8 + Self.across * Self.down * 8, d.prefix(8).elementsEqual(Array("KSNL0001".utf8)) else { return nil }
        data = d
    }

    private func number(at i: Int) -> Int {
        var n = 0
        for k in 0..<4 { n += Int(data[i + k]) << (8 * k) }
        return n
    }

    /// Red bytes of one picture, from the top left. Empty where there is none.
    private func decode(_ i: Int) -> [UInt8] {
        let start = number(at: 8 + i * 8), length = number(at: 12 + i * 8), wide = Self.wide
        guard length > 0, start + length <= data.count else { return [] }
        let file = data.subdata(in: start..<(start + length))
        guard let source = CGImageSourceCreateWithData(file as CFData, nil),
              let image = CGImageSourceCreateImageAtIndex(source, 0, nil),
              image.width == wide, image.height == wide,
              let space = CGColorSpace(name: CGColorSpace.sRGB) else { return [] }
        var bytes = [UInt8](repeating: 0, count: wide * wide * 4)
        let drawn = bytes.withUnsafeMutableBytes { (raw: UnsafeMutableRawBufferPointer) -> Bool in
            guard let context = CGContext(data: raw.baseAddress, width: wide, height: wide, bitsPerComponent: 8,
                                          bytesPerRow: wide * 4, space: space,
                                          bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return false }
            context.draw(image, in: CGRect(x: 0, y: 0, width: wide, height: wide))
            return true
        }
        guard drawn else { return [] }
        var grey = [UInt8](repeating: 0, count: wide * wide)
        for k in 0..<(wide * wide) { grey[k] = bytes[k * 4] }
        return grey
    }

    /// Light at a place, 0...1, read smoothly between pixels. Works over the date line and up to the poles.
    mutating func light(lat: Double, lon: Double) -> Double {
        var x = ((lon + 180) * Self.perDegree).truncatingRemainder(dividingBy: 21_600)
        if x < 0 { x += 21_600 }
        let y = min(max((90 - lat) * Self.perDegree, 0), 10_800)
        let i = min(Int(x / Self.useful), Self.across - 1), j = min(Int(y / Self.useful), Self.down - 1)
        let key = j * Self.across + i
        if pictures[key] == nil { pictures[key] = decode(key) }
        guard let p = pictures[key], !p.isEmpty else { return 0 }
        let u = x - Double(i) * Self.useful + Self.edge - 0.5, v = y - Double(j) * Self.useful + Self.edge - 0.5
        let a = Int(u), b = Int(v), f = u - Double(a), g = v - Double(b), k = b * Self.wide + a
        let top = Double(p[k]) * (1 - f) + Double(p[k + 1]) * f
        let low = Double(p[k + Self.wide]) * (1 - f) + Double(p[k + Self.wide + 1]) * f
        return (top * (1 - g) + low * g) / 255
    }
}

struct SkyTownLights: Sendable {
    struct Point: Sendable, Equatable {
        /// Kilometres from the origin.
        var east: Float
        var north: Float
        /// 0...1
        var strength: Float
        /// 0 deep orange ... 1 pale
        var warmth: Float
    }

    var origin: Coord
    /// Single lamps, at most `most`: whole streets near the origin, loose grains far away.
    var points: [Point]
    /// The soft light of towns, `side` * `side`, one byte each, row 0 at the north edge. Fades to 0 at `reach`.
    var glow: [UInt8]
    var side: Int
    /// Kilometres from the middle to the edge of `glow`.
    var reach: Double

    static let most = 30_000

    /// Nil when the pictures are missing or there is no light at all here. Takes a moment: not for the main thread.
    static func around(_ c: Coord, reach: Double = 130) -> SkyTownLights? {
        guard c.lat.isFinite, c.lon.isFinite, reach > 1, var pack = NightLightPack() else { return nil }
        let origin = Coord(lat: min(max(c.lat, -90), 90), lon: c.lon)
        let side = 256, cell = 2 * reach / Double(side)
        var raw = SkyTownField(side: side, reach: reach), brightest = 0.0
        for row in 0..<side {
            for column in 0..<side {
                let east = (Double(column) + 0.5) * cell - reach, north = reach - (Double(row) + 0.5) * cell
                let at = ground(origin, east: east, north: north)
                let v = pack.light(lat: at.lat, lon: at.lon)
                raw.values[row * side + column] = v
                brightest = max(brightest, v)
            }
        }
        guard brightest >= 0.03 else { return nil }
        var scatter = SkyTownScatter(origin: origin, raw: raw)
        scatter.roads()
        scatter.streets()
        return SkyTownLights(origin: c, points: scatter.points(most: most), glow: glow(raw), side: side, reach: reach)
    }

    private static func glow(_ raw: SkyTownField) -> [UInt8] {
        let side = raw.side, soft = raw.blurred(2), wide = raw.blurred(7)
        var out = [UInt8](repeating: 0, count: side * side)
        for row in 0..<side {
            for column in 0..<side {
                let x = (Double(column) + 0.5) / Double(side) * 2 - 1, y = (Double(row) + 0.5) / Double(side) * 2 - 1
                let k = min(1, max(0, (1 - (x * x + y * y).squareRoot()) / 0.3)), i = row * side + column
                let light = pow(min(1, max(0, soft.values[i])), 1.3) * (0.4 + 0.6 * wide.values[i])
                let fade = k * k * (3 - 2 * k), byte: Double = light * fade * 255 + 0.5
                out[i] = UInt8(min(255.0, max(0.0, byte)))
            }
        }
        return out
    }

    /// The place so many kilometres east and north of `o`, measured as `SkyMapCamera.place` does.
    static func ground(_ o: Coord, east: Double, north: Double) -> Coord {
        let d = (east * east + north * north).squareRoot() / GeoMath.earthRadiusKm, b = atan2(east, north), p = GeoMath.rad(o.lat)
        let up: Double = sin(p) * cos(d) + cos(p) * sin(d) * cos(b), s = min(1.0, max(-1.0, up))
        let across: Double = sin(b) * sin(d) * cos(p), along: Double = cos(d) - sin(p) * s
        return Coord(lat: GeoMath.deg(asin(s)), lon: o.lon + GeoMath.deg(atan2(across, along)))
    }

    /// The other way round.
    static func place(_ o: Coord, _ c: Coord) -> (east: Double, north: Double) {
        let p = GeoMath.rad(o.lat), q = GeoMath.rad(c.lat), l = GeoMath.rad(c.lon - o.lon)
        let across: Double = sin(l) * cos(q), along: Double = cos(p) * sin(q) - sin(p) * cos(q) * cos(l)
        let km = GeoMath.distanceKm(o, c), b = atan2(across, along)
        return (km * sin(b), km * cos(b))
    }
}

/// A square of values round the origin, row 0 at the north edge.
struct SkyTownField {
    var side: Int
    var reach: Double
    var values: [Double]

    init(side: Int, reach: Double) {
        self.side = side
        self.reach = reach
        values = [Double](repeating: 0, count: side * side)
    }

    /// Read smoothly between cells. 0 outside.
    func read(_ east: Double, _ north: Double) -> Double {
        let cell = 2 * reach / Double(side), x = (east + reach) / cell - 0.5, y = (reach - north) / cell - 0.5
        guard x >= 0, y >= 0, x < Double(side - 1), y < Double(side - 1) else { return 0 }
        let i = Int(x), j = Int(y), f = x - Double(i), g = y - Double(j), k = j * side + i
        let top = values[k] * (1 - f) + values[k + 1] * f, low = values[k + side] * (1 - f) + values[k + side + 1] * f
        return top * (1 - g) + low * g
    }

    /// Averaged three times over `w` cells to each side, which is close to a true soft blur.
    func blurred(_ w: Int) -> SkyTownField {
        var out = self
        for _ in 0..<3 {
            out.smooth(w, step: 1, line: side)
            out.smooth(w, step: side, line: 1)
        }
        return out
    }

    private mutating func smooth(_ w: Int, step: Int, line: Int) {
        var one = [Double](repeating: 0, count: side)
        let share = 1 / Double(2 * w + 1), last = side - 1
        for l in 0..<side {
            let start = l * line
            for i in 0..<side { one[i] = values[start + i * step] }
            var sum = 0.0
            for i in -w...w { sum += one[min(last, max(0, i))] }
            for i in 0..<side {
                values[start + i * step] = sum * share
                sum += one[min(last, i + w + 1)] - one[max(0, i - w)]
            }
        }
    }
}

/// The same rolls every time for the same seed.
struct SkyTownDice {
    var state: UInt64

    static func mix(_ v: UInt64) -> UInt64 {
        var z = v
        z = (z ^ (z >> 30)) &* 0xBF58476D1CE4E5B9
        z = (z ^ (z >> 27)) &* 0x94D049BB133111EB
        return z ^ (z >> 31)
    }

    /// 0..<1
    mutating func roll() -> Double {
        state = state &+ 0x9E3779B97F4A7C15
        return Double(Self.mix(state) >> 11) / 9_007_199_254_740_992
    }
}

/// Puts lamps along made-up roads and streets, as many as the light of the place asks for.
private struct SkyTownScatter {
    /// A part of town: its streets run one way and across, and it is busy or quiet as a whole.
    struct Quarter { var east: Double, north: Double, angle: Double, busy: Double, loose: Double, pale: Double, seed: UInt64 }
    struct Start { var east: Double, north: Double, dice: SkyTownDice }
    struct Lamp { var rank: Double, point: SkyTownLights.Point }

    /// Kilometres between quarters, and between the squares that streets start from.
    static let roomy = 4.5, tight = 2.0
    static let streetsEach = 24, roadShare = 1.6
    /// The view is close enough to the land round the origin to show every street, so there are more of them there.
    static let streetsClose = 84, closeUp = 22.0
    /// Kilometres at which lamps thin out to half, and at which half of them stand alone instead of in a street.
    static let far = 32.0, whole = 45.0

    let origin: Coord
    let reach: Double
    let town: SkyTownField, near: SkyTownField, heart: SkyTownField
    let quarters: [Quarter]
    let many: Int
    let buckets: [[Int]]
    var lamps: [Lamp] = []

    init(origin: Coord, raw: SkyTownField) {
        self.origin = origin
        reach = raw.reach
        let near = raw.blurred(1)
        // The pictures bleed light over the edge of a town, out to sea too. This takes most of it back.
        var town = raw
        for i in 0..<raw.values.count {
            let v = raw.values[i], sharp: Double = v + 0.9 * (v - near.values[i]) - 0.02
            town.values[i] = min(1.0, max(0.0, sharp))
        }
        self.town = town
        self.near = near
        heart = raw.blurred(4)
        var quarters: [Quarter] = []
        for start in Self.starts(origin, size: Self.roomy, salt: 1, reach: raw.reach) {
            var dice = start.dice
            let angle = dice.roll() * .pi / 2, busy = dice.roll(), loose = dice.roll(), pale = dice.roll()
            quarters.append(Quarter(east: start.east, north: start.north, angle: angle, busy: busy, loose: loose, pale: pale, seed: dice.state))
        }
        self.quarters = quarters
        let many = max(1, Int((2 * raw.reach / Self.roomy).rounded(.up)))
        var buckets = [[Int]](repeating: [], count: many * many)
        for (i, q) in quarters.enumerated() {
            buckets[Self.bucket(q.north, raw.reach, many) * many + Self.bucket(q.east, raw.reach, many)].append(i)
        }
        self.many = many
        self.buckets = buckets
    }

    private static func bucket(_ km: Double, _ reach: Double, _ many: Int) -> Int { min(many - 1, max(0, Int((km + reach) / roomy))) }

    private func close(to east: Double, _ north: Double) -> [Int] {
        let a = Self.bucket(east, reach, many), b = Self.bucket(north, reach, many)
        var found: [Int] = []
        for y in max(0, b - 1)...min(many - 1, b + 1) {
            for x in max(0, a - 1)...min(many - 1, a + 1) { found.append(contentsOf: buckets[y * many + x]) }
        }
        return found
    }

    /// One uneven starting point in every square of `size` km, fixed to the Earth and not to the origin.
    private static func starts(_ o: Coord, size: Double, salt: UInt64, reach: Double) -> [Start] {
        let km = GeoMath.earthRadiusKm * .pi / 180, high = size / km, span = (reach + size) / km
        let rows = Int(180 / high)
        let first = max(0, Int((o.lat - span + 90) / high)), last = min(rows - 1, Int((o.lat + span + 90) / high))
        var out: [Start] = []
        guard first <= last else { return out }
        for row in first...last {
            let lat = (Double(row) + 0.5) * high - 90
            let columns = max(1, Int(360 * km * cos(GeoMath.rad(lat)) / size)), each = 360 / Double(columns)
            let narrow = min(cos(GeoMath.rad(lat - high)), cos(GeoMath.rad(lat + high)))
            let half = narrow > 0.02 ? span / narrow : 999
            var from = 0, count = columns
            if half < 179 {
                from = Int(((o.lon - half + 180) / each).rounded(.down))
                count = min(columns, Int(2 * half / each) + 2)
            }
            for k in from..<(from + count) {
                let column = ((k % columns) + columns) % columns
                let seed = (UInt64(row) &* 0x9E3779B1 &+ UInt64(column)) &* 0x100000001B3 &+ salt
                var dice = SkyTownDice(state: SkyTownDice.mix(seed))
                let y = (Double(row) + dice.roll()) * high - 90, x = (Double(column) + dice.roll()) * each - 180
                let p = SkyTownLights.place(o, Coord(lat: y, lon: x))
                if p.east * p.east + p.north * p.north < reach * reach { out.append(Start(east: p.east, north: p.north, dice: dice)) }
            }
        }
        return out
    }

    /// One lamp, if there is enough light here for it. `street` is the roll its street shares: near the origin a street
    /// shows as a whole or not at all, far away its lamps are picked one by one.
    private mutating func lamp(_ east: Double, _ north: Double, want: Double, street: Double, main: Bool, pale: Double, _ dice: inout SkyTownDice) {
        var u = dice.roll()
        let alone = dice.roll(), s = dice.roll(), w = dice.roll(), light = town.read(east, north)
        guard light > 0.015 else { return }
        let away = east * east + north * north
        if alone < 1 / (1 + away / (Self.whole * Self.whole)) {
            if u > 0.88 { return }
            u = street * 0.94 + u * 0.06
        }
        let core: Double = 0.45 + 0.55 * heart.read(east, north), thin: Double = 1 + away / (Self.far * Self.far)
        let keep: Double = want * pow(light, 1.6) * core / thin
        guard u < keep else { return }
        let own: Double = main ? 0.45 + 0.55 * s * s : 0.16 + 0.84 * s * s * s * s
        let base: Double = main ? 0.30 : 0.12, warmth: Double = base + 0.4 * pale + 0.35 * w * w
        let point = SkyTownLights.Point(east: Float(east), north: Float(north), strength: Float(own * (0.35 + 0.65 * light)),
                                        warmth: Float(min(1.0, warmth)))
        lamps.append(Lamp(rank: u / keep, point: point))
    }

    /// Main roads join two quarters when no third lies nearer to both.
    mutating func roads() {
        for (i, p) in quarters.enumerated() where near.read(p.east, p.north) > 0.02 {
            let around = close(to: p.east, p.north)
            for j in around where j > i {
                let k = quarters[j], long = Self.apart(p, k)
                let blocked = around.contains { m in
                    m != i && m != j && max(Self.apart(quarters[m], p), Self.apart(quarters[m], k)) < long
                }
                let length = long.squareRoot()
                if blocked || length < 0.3 { continue }
                var dice = SkyTownDice(state: SkyTownDice.mix(p.seed ^ k.seed))
                let ux = (k.east - p.east) / length, uy = (k.north - p.north) / length
                let bow = (dice.roll() - 0.5) * 0.13 * length, sway = (dice.roll() - 0.5) * 0.07 * length
                let busy = 0.12 + 0.88 * pow(dice.roll(), 1.5), street = dice.roll() * 0.5
                var s = 0.0
                while s < length {
                    let t = s / length * .pi
                    let off: Double = bow * sin(t) + sway * sin(2 * t) + (dice.roll() - 0.5) * 0.05
                    let east: Double = p.east + ux * s - uy * off, north: Double = p.north + uy * s + ux * off
                    lamp(east, north, want: busy * Self.roadShare, street: street, main: true, pale: p.pale, &dice)
                    s += 0.13 + 0.09 * dice.roll()
                }
            }
        }
    }

    private static func apart(_ a: Quarter, _ b: Quarter) -> Double {
        (a.east - b.east) * (a.east - b.east) + (a.north - b.north) * (a.north - b.north)
    }

    /// Short streets that follow the way their quarter lies.
    mutating func streets() {
        for start in Self.starts(origin, size: Self.tight, salt: 2, reach: reach) where near.read(start.east, start.north) > 0.02 {
            var dice = start.dice
            let atHome = start.east * start.east + start.north * start.north < Self.closeUp * Self.closeUp
            for _ in 0..<(atHome ? Self.streetsClose : Self.streetsEach) {
                let x = start.east + (dice.roll() - 0.5) * Self.tight * 1.3, y = start.north + (dice.roll() - 0.5) * Self.tight * 1.3
                // Asked for a little beside the street, so that quarters run into each other.
                let wx = x + (dice.roll() - 0.5) * 1.2, wy = y + (dice.roll() - 0.5) * 1.2
                var best = -1, least = Double.infinity
                for i in close(to: wx, wy) {
                    let dx = quarters[i].east - wx, dy = quarters[i].north - wy, d = dx * dx + dy * dy
                    if d < least { least = d; best = i }
                }
                let lean = dice.roll(), turn = dice.roll(), long = dice.roll(), bend = (dice.roll() - 0.5) * 0.4
                let busy = dice.roll(), street = dice.roll(), length = 0.35 + 3.2 * long * long * long
                if best < 0 { continue }
                let q = quarters[best], across: Double = turn < 0.5 ? .pi / 2 : 0
                let angle: Double = q.angle + across + (lean - 0.5) * 1.5 * q.loose * q.loose
                let want: Double = (0.12 + 1.1 * pow(q.busy, 1.5)) * (0.25 + 0.75 * busy)
                var s = -length / 2
                while s < length / 2 {
                    let a = angle + bend * s / length
                    let east: Double = x + cos(a) * s + (dice.roll() - 0.5) * 0.05
                    let north: Double = y + sin(a) * s + (dice.roll() - 0.5) * 0.05
                    lamp(east, north, want: want, street: street, main: false, pale: q.pale, &dice)
                    s += 0.12 + 0.09 * dice.roll()
                }
            }
        }
    }

    /// The lamps found. Where there are too many, the ones the light asks for most.
    func points(most: Int) -> [SkyTownLights.Point] {
        guard lamps.count > most else { return lamps.map(\.point) }
        return lamps.sorted { $0.rank < $1.rank }.prefix(most).map(\.point)
    }
}
