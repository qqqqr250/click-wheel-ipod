import SwiftUI

private enum WheelZone {
    case none, center, menu, next, playPause, previous
}

private struct WheelActions {
    let onTurn: (Double) -> Void
    let onScroll: (Int) -> Void
    let onMenu: () -> Void
    let onSelect: () -> Void
    let onPrevious: () -> Void
    let onNext: () -> Void
    let onPlayPause: () -> Void
}

/// The scroll wheel: drag around the ring to turn it and step through menus;
/// press MENU, the centre button, and the playback buttons for navigation.
@MainActor
struct ClickWheel: View {
    let size: CGFloat
    let onTurn: (Double) -> Void
    let onScroll: (Int) -> Void
    let onMenu: () -> Void
    let onSelect: () -> Void
    let onPrevious: () -> Void
    let onNext: () -> Void
    let onPlayPause: () -> Void
    var hapticsEnabled: Bool = true
    var tickDegrees: Double = 20
    @Environment(\.ipodColors) private var colors

    @State private var pressed: WheelZone = .none
    @State private var dragging = false
    @State private var lastAngle: Double = 0
    @State private var accumulated: Double = 0
    @State private var totalMove: Double = 0
    @State private var lastX: Double = 0
    @State private var lastY: Double = 0
    @State private var lastTime: Double = 0
    @State private var downDist: Double = 0
    @State private var downZone: WheelZone = .none

    private static let centerFraction: CGFloat = 0.355

    var body: some View {
        ZStack {
            Canvas { context, canvasSize in
                drawWheel(context: &context, size: canvasSize)
            }
            Color.clear
                .contentShape(Circle())
                .gesture(
                    DragGesture(minimumDistance: 0, coordinateSpace: .local)
                        .onChanged { value in handleChanged(value) }
                        .onEnded { value in handleEnded(value) }
                )
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
    }

    // MARK: - Geometry

    private func zoneFor(_ location: CGPoint, in side: CGFloat) -> WheelZone {
        let w = Double(side)
        let dx = Double(location.x) - w / 2
        let dy = Double(location.y) - w / 2
        let dist = (dx * dx + dy * dy).squareRoot()
        let radius = w / 2
        let centerRadius = radius * Double(Self.centerFraction)
        if dist > radius * 1.02 { return .none }
        if dist <= centerRadius { return .center }
        let degrees = atan2(dy, dx) * 180 / .pi
        if degrees > -135 && degrees <= -45 { return .menu }
        if degrees > -45 && degrees <= 45 { return .next }
        if degrees > 45 && degrees <= 135 { return .playPause }
        return .previous
    }

    // MARK: - Gesture

    private func handleChanged(_ value: DragGesture.Value) {
        let side = Double(size)
        let cx = side / 2
        let cy = side / 2
        let radius = side / 2
        let centerRadius = radius * Double(Self.centerFraction)

        if !dragging {
            dragging = true
            let lx = Double(value.startLocation.x)
            let ly = Double(value.startLocation.y)
            let dx = lx - cx
            let dy = ly - cy
            downDist = (dx * dx + dy * dy).squareRoot()
            downZone = zoneFor(value.startLocation, in: size)
            pressed = downZone
            lastAngle = atan2(dy, dx)
            accumulated = 0
            totalMove = 0
            lastX = lx
            lastY = ly
            lastTime = Date().timeIntervalSince1970 * 1000
        }

        let px = Double(value.location.x)
        let py = Double(value.location.y)
        let move = ((px - lastX) * (px - lastX) + (py - lastY) * (py - lastY)).squareRoot()
        totalMove += move

        if downDist > centerRadius * 1.05 && move > 0 {
            let angle = atan2(py - cy, px - cx)
            var deltaDegrees = (angle - lastAngle) * 180 / .pi
            if deltaDegrees > 180 { deltaDegrees -= 360 }
            if deltaDegrees < -180 { deltaDegrees += 360 }
            lastAngle = angle

            let now = Date().timeIntervalSince1970 * 1000
            let dt = max(now - lastTime, 1)
            let speed = abs(deltaDegrees) / dt
            let acceleration = 1 + min(max(speed * 4, 0), 1.8)
            accumulated += deltaDegrees * acceleration
            lastTime = now

            onTurn(deltaDegrees * acceleration)

            let steps = Int(accumulated / tickDegrees)
            if steps != 0 {
                onScroll(steps)
                accumulated -= Double(steps) * tickDegrees
                if hapticsEnabled {
                    WheelHaptics.tick()
                }
                for _ in 0..<min(abs(steps), 4) {
                    WheelSound.shared.play()
                }
            }
        }

        lastX = px
        lastY = py
    }

    private func handleEnded(_ value: DragGesture.Value) {
        let zone = downZone
        let moved = totalMove
        dragging = false
        pressed = .none
        if moved < 10 {
            if hapticsEnabled && zone != .none {
                WheelHaptics.tick()
            }
            switch zone {
            case .center:
                WheelSound.shared.play()
                onSelect()
            case .menu:
                WheelSound.shared.play()
                onMenu()
            case .previous:
                WheelSound.shared.play()
                onPrevious()
            case .next:
                WheelSound.shared.play()
                onNext()
            case .playPause:
                WheelSound.shared.play()
                onPlayPause()
            case .none:
                break
            }
        }
    }

    // MARK: - Drawing

    private func drawWheel(context: inout GraphicsContext, size canvas: CGSize) {
        let w = canvas.width
        let h = canvas.height
        let radius = min(w, h) / 2
        let c = CGPoint(x: w / 2, y: h / 2)
        let centerRadius = radius * Self.centerFraction

        // Wheel body
        let bodyRect = CGRect(x: c.x - radius, y: c.y - radius, width: radius * 2, height: radius * 2)
        context.fill(
            Path(ellipseIn: bodyRect),
            with: .radialGradient(
                Gradient(colors: [colors.wheelLight, colors.wheelMid, colors.wheelDark]),
                center: c,
                startRadius: 0,
                endRadius: radius
            )
        )
        context.stroke(
            Path(ellipseIn: bodyRect),
            with: .color(colors.wheelEdge),
            lineWidth: radius * 0.018
        )
        let highlightR = radius - radius * 0.03
        context.stroke(
            Path(ellipseIn: ellipseRect(c, highlightR)),
            with: .color(colors.wheelHighlight),
            lineWidth: radius * 0.012
        )

        // Groove between ring and center button
        let grooveR = centerRadius + radius * 0.014
        context.stroke(
            Path(ellipseIn: ellipseRect(c, grooveR)),
            with: .color(colors.wheelGroove),
            lineWidth: radius * 0.014
        )

        // Center button
        let centerRect = ellipseRect(c, centerRadius)
        context.fill(
            Path(ellipseIn: centerRect),
            with: .radialGradient(
                Gradient(colors: [colors.wheelCenterTop, colors.wheelCenterBottom]),
                center: c,
                startRadius: 0,
                endRadius: centerRadius
            )
        )
        context.stroke(
            Path(ellipseIn: centerRect),
            with: .color(colors.wheelEdge),
            lineWidth: radius * 0.009
        )

        // Touch feedback
        switch pressed {
        case .center:
            context.fill(Path(ellipseIn: centerRect), with: .color(colors.wheelTouch))
        case .menu:
            let p = CGPoint(x: c.x, y: c.y - radius * 0.64)
            context.fill(Path(ellipseIn: ellipseRect(p, radius * 0.24)), with: .color(colors.wheelTouch))
        case .playPause:
            let p = CGPoint(x: c.x, y: c.y + radius * 0.64)
            context.fill(Path(ellipseIn: ellipseRect(p, radius * 0.24)), with: .color(colors.wheelTouch))
        case .previous:
            let p = CGPoint(x: c.x - radius * 0.64, y: c.y)
            context.fill(Path(ellipseIn: ellipseRect(p, radius * 0.24)), with: .color(colors.wheelTouch))
        case .next:
            let p = CGPoint(x: c.x + radius * 0.64, y: c.y)
            context.fill(Path(ellipseIn: ellipseRect(p, radius * 0.24)), with: .color(colors.wheelTouch))
        case .none:
            break
        }

        // MENU label
        let label = Text("MENU")
            .font(.system(size: radius * 0.15, weight: .medium))
            .foregroundColor(colors.wheelLabel)
        context.draw(
            label,
            at: CGPoint(x: c.x, y: c.y - radius * 0.64),
            anchor: .center
        )

        let glyph = radius * 0.125
        drawPlayPause(context: &context, center: CGPoint(x: c.x, y: c.y + radius * 0.64), s: glyph, color: colors.wheelLabel)
        drawNext(context: &context, center: CGPoint(x: c.x + radius * 0.64, y: c.y), s: glyph, color: colors.wheelLabel)

        // Mirrored previous glyph
        context.drawLayer { layer in
            layer.translateBy(x: c.x - radius * 0.64, y: c.y)
            layer.scaleBy(x: -1, y: 1)
            drawNext(context: &layer, center: .zero, s: glyph, color: colors.wheelLabel)
        }
    }

    private func ellipseRect(_ center: CGPoint, _ radius: CGFloat) -> CGRect {
        CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)
    }

    private func rectPath(_ rect: CGRect) -> Path {
        var path = Path()
        path.addRect(rect)
        return path
    }

    private func drawPlayPause(context: inout GraphicsContext, center: CGPoint, s: CGFloat, color: Color) {
        let left = center.x - s * 1.05
        let top = center.y - s * 0.5
        var triangle = Path()
        triangle.move(to: CGPoint(x: left, y: top))
        triangle.addLine(to: CGPoint(x: left + s * 0.85, y: center.y))
        triangle.addLine(to: CGPoint(x: left, y: top + s))
        triangle.closeSubpath()
        context.fill(triangle, with: .color(color))

        let barW = s * 0.22
        let bar1 = left + s * 1.05
        let bar2 = bar1 + barW + s * 0.2
        context.fill(
            rectPath(CGRect(x: bar1, y: top, width: barW, height: s)),
            with: .color(color)
        )
        context.fill(
            rectPath(CGRect(x: bar2, y: top, width: barW, height: s)),
            with: .color(color)
        )
    }

    private func drawNext(context: inout GraphicsContext, center: CGPoint, s: CGFloat, color: Color) {
        let top = center.y - s * 0.5
        let triangleW = s * 0.6
        let total = triangleW * 1.86 + s * 0.2
        var x = center.x - total / 2
        for _ in 0..<2 {
            var p = Path()
            p.move(to: CGPoint(x: x, y: top))
            p.addLine(to: CGPoint(x: x + triangleW, y: center.y))
            p.addLine(to: CGPoint(x: x, y: top + s))
            p.closeSubpath()
            context.fill(p, with: .color(color))
            x += triangleW * 0.86
        }
        context.fill(
            rectPath(CGRect(x: x + triangleW * 0.14, y: top, width: s * 0.18, height: s)),
            with: .color(color)
        )
    }
}
