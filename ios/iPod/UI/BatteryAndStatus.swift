import Combine
import SwiftUI
import UIKit

/// Battery level for the status bar, refreshed as the device reports changes.
@MainActor
final class BatteryMonitor: ObservableObject {
    static let shared = BatteryMonitor()

    @Published private(set) var level: Double = 1.0
    private var observer: NSObjectProtocol?

    private init() {
        UIDevice.current.isBatteryMonitoringEnabled = true
        update()
        observer = NotificationCenter.default.addObserver(
            forName: UIDevice.batteryLevelDidChangeNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.update()
            }
        }
    }

    private func update() {
        let raw = UIDevice.current.batteryLevel
        level = raw < 0 ? 1.0 : Double(raw)
    }
}

struct StatusBar: View {
    let title: String
    let playing: Bool
    let battery: Double
    let height: CGFloat
    @Environment(\.ipodColors) private var colors

    var body: some View {
        ZStack {
            if playing {
                PlayGlyph()
                    .fill(colors.screenStatus)
                    .frame(width: height * 0.30, height: height * 0.30)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.leading, height * 0.35)
            }
            Text(title)
                .font(.system(size: height * 0.42, weight: .semibold))
                .foregroundColor(colors.screenText)
                .lineLimit(1)
                .minimumScaleFactor(0.55)
                .padding(.horizontal, height * 1.55)
            BatteryView(level: battery)
                .frame(width: height * 0.38 * 1.75, height: height * 0.38)
                .frame(maxWidth: .infinity, alignment: .trailing)
                .padding(.trailing, height * 0.35)
        }
        .frame(maxWidth: .infinity)
        .frame(height: height)
    }
}

struct PlayGlyph: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX + rect.width * 0.18, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.minX + rect.width * 0.92, y: rect.midY))
        path.addLine(to: CGPoint(x: rect.minX + rect.width * 0.18, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}

struct BatteryView: View {
    let level: Double
    @Environment(\.ipodColors) private var colors

    var body: some View {
        Canvas { context, size in
            let h = size.height
            let stroke = h * 0.11
            let nubW = h * 0.16
            let bodyW = size.width - nubW - stroke * 0.5
            let color = colors.screenStatus

            let bodyRect = CGRect(
                x: stroke / 2,
                y: stroke / 2,
                width: max(bodyW - stroke, 0),
                height: h - stroke
            )
            context.stroke(
                Path(roundedRect: bodyRect, cornerRadius: h * 0.14),
                with: .color(color),
                lineWidth: stroke
            )
            let nubRect = CGRect(x: bodyW, y: h * 0.30, width: nubW * 0.7, height: h * 0.4)
            context.fill(
                Path(roundedRect: nubRect, cornerRadius: h * 0.05),
                with: .color(color)
            )

            let pad = stroke * 1.7
            let maxFill = max(bodyW - stroke - pad * 2, 0)
            let clamped = min(max(level, 0), 1)
            let fillW = maxFill * clamped
            if fillW > 0 {
                let fillRect = CGRect(x: pad, y: pad, width: fillW, height: max(h - pad * 2, 0))
                context.fill(
                    Path(roundedRect: fillRect, cornerRadius: h * 0.06),
                    with: .color(color)
                )
            }
        }
    }
}

/// The little musical note shown when artwork is missing.
struct NoteGlyph: View {
    let size: CGFloat
    let color: Color

    var body: some View {
        Canvas { context, canvasSize in
            let w = canvasSize.width
            let h = canvasSize.height
            let head = w * 0.30
            let headCenter = CGPoint(x: w * 0.32, y: h * 0.78)
            context.fill(
                Path(ellipseIn: CGRect(
                    x: headCenter.x - head,
                    y: headCenter.y - head,
                    width: head * 2,
                    height: head * 2
                )),
                with: .color(color)
            )
            var stem = Path()
            stem.addRect(CGRect(x: w * 0.54, y: h * 0.08, width: w * 0.09, height: h * 0.70))
            context.fill(stem, with: .color(color))
            var flag = Path()
            flag.move(to: CGPoint(x: w * 0.60, y: h * 0.10))
            flag.addLine(to: CGPoint(x: w * 0.92, y: h * 0.24))
            flag.addLine(to: CGPoint(x: w * 0.92, y: h * 0.42))
            flag.addLine(to: CGPoint(x: w * 0.60, y: h * 0.30))
            flag.closeSubpath()
            context.fill(flag, with: .color(color))
        }
        .frame(width: size, height: size)
    }
}

struct CheckmarkView: View {
    let color: Color
    let height: CGFloat

    var body: some View {
        Canvas { context, size in
            var path = Path()
            path.move(to: CGPoint(x: size.width * 0.08, y: size.height * 0.52))
            path.addLine(to: CGPoint(x: size.width * 0.40, y: size.height * 0.84))
            path.addLine(to: CGPoint(x: size.width * 0.94, y: size.height * 0.16))
            context.stroke(
                path,
                with: .color(color),
                style: StrokeStyle(lineWidth: size.width * 0.14, lineCap: .butt, lineJoin: .miter)
            )
        }
        .frame(width: height, height: height)
        .padding(height * 0.10)
    }
}

struct ChevronView: View {
    let color: Color
    let height: CGFloat

    var body: some View {
        Canvas { context, size in
            var path = Path()
            path.move(to: CGPoint(x: size.width * 0.2, y: size.height * 0.08))
            path.addLine(to: CGPoint(x: size.width * 0.75, y: size.height * 0.5))
            path.addLine(to: CGPoint(x: size.width * 0.2, y: size.height * 0.92))
            context.stroke(
                path,
                with: .color(color),
                style: StrokeStyle(lineWidth: size.width * 0.22, lineCap: .butt, lineJoin: .miter)
            )
        }
        .frame(width: height * 0.55, height: height)
    }
}
