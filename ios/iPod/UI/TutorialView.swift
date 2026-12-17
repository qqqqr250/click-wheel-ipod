import SwiftUI

private enum TutorialZone {
    case scroll, menu, center, playback
}

private struct TutorialStep {
    let title: String
    let body: String
    let zone: TutorialZone
}

private let tutorialSteps: [TutorialStep] = [
    TutorialStep(
        title: "Turn the wheel",
        body: "Drag around the outer ring to scroll. A faster turn moves further, just like the real click wheel.",
        zone: .scroll
    ),
    TutorialStep(
        title: "Press MENU",
        body: "The top of the wheel goes back one screen. Swiping from the left edge does the same thing.",
        zone: .menu
    ),
    TutorialStep(
        title: "Choose",
        body: "Press the centre button to open the highlighted menu or play the selected song.",
        zone: .center
    ),
    TutorialStep(
        title: "Playback",
        body: "The bottom button plays or pauses, and the sides skip tracks. On Now Playing, turn the wheel to change volume.",
        zone: .playback
    ),
]

/// First-run guide that explains the wheel in four short pages. Purely
/// in-screen and dismissable at any time.
struct TutorialOverlay: View {
    let onDone: () -> Void
    @State private var page = 0
    @Environment(\.ipodColors) private var colors

    var body: some View {
        let step = tutorialSteps[min(page, tutorialSteps.count - 1)]
        ZStack {
            Color(argb: 0xCC000000)
                .ignoresSafeArea()
            VStack(spacing: 0) {
                Text("Using your iPod")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundColor(colors.screenText)
                Spacer().frame(height: 12)
                TutorialWheel(zone: step.zone, accent: colors.selectBottom)
                    .frame(width: 196, height: 196)
                Spacer().frame(height: 14)
                Text(step.title)
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundColor(colors.screenText)
                    .multilineTextAlignment(.center)
                Spacer().frame(height: 4)
                Text(step.body)
                    .font(.system(size: 13))
                    .foregroundColor(colors.screenDim)
                    .multilineTextAlignment(.center)
                    .lineSpacing(4)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer().frame(height: 14)
                HStack(spacing: 6) {
                    ForEach(tutorialSteps.indices, id: \.self) { index in
                        Circle()
                            .fill(index == page
                                ? colors.selectBottom
                                : colors.screenDim.opacity(0.35))
                            .frame(width: index == page ? 7 : 5, height: index == page ? 7 : 5)
                    }
                }
                Spacer().frame(height: 8)
                HStack {
                    Button(action: onDone) {
                        Text("Skip")
                            .font(.system(size: 15, weight: .medium))
                            .foregroundColor(colors.screenDim)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 8)
                    }
                    Spacer()
                    Button(action: {
                        if page >= tutorialSteps.count - 1 {
                            onDone()
                        } else {
                            page += 1
                        }
                    }) {
                        Text(page >= tutorialSteps.count - 1 ? "Done" : "Next")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundColor(colors.selectBottom)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 8)
                    }
                }
            }
            .padding(.horizontal, 22)
            .padding(.vertical, 18)
            .frame(maxWidth: 420)
            .background(
                RoundedRectangle(cornerRadius: 22, style: .continuous)
                    .fill(colors.screenBg)
            )
            .padding(.horizontal, 24)
        }
    }
}

private struct TutorialWheel: View {
    let zone: TutorialZone
    let accent: Color

    var body: some View {
        GeometryReader { geo in
            let side = min(geo.size.width, geo.size.height)
            let center = CGPoint(x: geo.size.width / 2, y: geo.size.height / 2)
            let radius = side / 2
            ZStack {
                Canvas { context, _ in
                    let centerRadius = radius * 0.355
                    let bodyRect = CGRect(
                        x: center.x - radius,
                        y: center.y - radius,
                        width: radius * 2,
                        height: radius * 2
                    )
                    context.fill(
                        Path(ellipseIn: bodyRect),
                        with: .radialGradient(
                            Gradient(colors: [
                                Color(argb: 0xFFFCFCFD),
                                Color(argb: 0xFFEDEDF0),
                                Color(argb: 0xFFC8C8CF),
                            ]),
                            center: center,
                            startRadius: 0,
                            endRadius: radius
                        )
                    )
                    context.stroke(
                        Path(ellipseIn: bodyRect),
                        with: .color(Color(argb: 0x33000000)),
                        lineWidth: radius * 0.02
                    )
                    context.stroke(
                        Path(ellipseIn: rect(center, radius - radius * 0.03)),
                        with: .color(Color(argb: 0x2FFFFFFF)),
                        lineWidth: radius * 0.014
                    )
                    context.stroke(
                        Path(ellipseIn: rect(center, centerRadius + radius * 0.014)),
                        with: .color(Color(argb: 0x14000000)),
                        lineWidth: radius * 0.014
                    )
                    let centerRect = rect(center, centerRadius)
                    context.fill(
                        Path(ellipseIn: centerRect),
                        with: .radialGradient(
                            Gradient(colors: [Color.white, Color(argb: 0xFFF1F1F4)]),
                            center: center,
                            startRadius: 0,
                            endRadius: centerRadius
                        )
                    )
                    context.stroke(
                        Path(ellipseIn: centerRect),
                        with: .color(Color(argb: 0x33000000)),
                        lineWidth: radius * 0.01
                    )

                    switch zone {
                    case .scroll:
                        var arc = Path()
                        arc.addArc(
                            center: center,
                            radius: radius * 0.80,
                            startAngle: .degrees(-80),
                            endAngle: .degrees(130),
                            clockwise: false
                        )
                        context.stroke(
                            arc,
                            with: .color(accent.opacity(0.35)),
                            style: StrokeStyle(lineWidth: radius * 0.10, lineCap: .butt)
                        )
                        let angle = -35.0 * Double.pi / 180.0
                        let dot = CGPoint(
                            x: center.x + radius * 0.80 * CGFloat(cos(angle)),
                            y: center.y + radius * 0.80 * CGFloat(sin(angle))
                        )
                        let r = radius * 0.065
                        context.fill(
                            Path(ellipseIn: CGRect(x: dot.x - r, y: dot.y - r, width: r * 2, height: r * 2)),
                            with: .color(accent)
                        )
                    case .menu:
                        ringSegment(context: &context, center: center, radius: radius, innerRadius: centerRadius + radius * 0.014, start: 225, sweep: 90, color: accent.opacity(0.30))
                    case .center:
                        context.fill(
                            Path(ellipseIn: rect(center, centerRadius)),
                            with: .color(accent.opacity(0.30))
                        )
                    case .playback:
                        ringSegment(context: &context, center: center, radius: radius, innerRadius: centerRadius + radius * 0.014, start: 45, sweep: 90, color: accent.opacity(0.30))
                        ringSegment(context: &context, center: center, radius: radius, innerRadius: centerRadius + radius * 0.014, start: 135, sweep: 90, color: accent.opacity(0.18))
                        ringSegment(context: &context, center: center, radius: radius, innerRadius: centerRadius + radius * 0.014, start: 315, sweep: 90, color: accent.opacity(0.18))
                    }
                }

                let labelColor = Color(argb: 0xFF74747A)
                Text("MENU")
                    .font(.system(size: radius * 0.15, weight: .medium))
                    .foregroundColor(labelColor)
                    .position(x: center.x, y: center.y - radius * 0.64)
                Text("◀◀")
                    .font(.system(size: radius * 0.13, weight: .medium))
                    .foregroundColor(labelColor)
                    .position(x: center.x - radius * 0.64, y: center.y)
                Text("▶▶")
                    .font(.system(size: radius * 0.13, weight: .medium))
                    .foregroundColor(labelColor)
                    .position(x: center.x + radius * 0.64, y: center.y)
                Text("▶❙❙")
                    .font(.system(size: radius * 0.13, weight: .medium))
                    .foregroundColor(labelColor)
                    .position(x: center.x, y: center.y + radius * 0.64)
            }
        }
    }

    private func rect(_ center: CGPoint, _ radius: CGFloat) -> CGRect {
        CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)
    }

    private func ringSegment(
        context: inout GraphicsContext,
        center: CGPoint,
        radius: CGFloat,
        innerRadius: CGFloat,
        start: Double,
        sweep: Double,
        color: Color
    ) {
        let mid = (radius + innerRadius) / 2
        var path = Path()
        path.addArc(
            center: center,
            radius: mid,
            startAngle: .degrees(start),
            endAngle: .degrees(start + sweep),
            clockwise: false
        )
        context.stroke(
            path,
            with: .color(color),
            style: StrokeStyle(lineWidth: radius - innerRadius, lineCap: .butt)
        )
    }
}
