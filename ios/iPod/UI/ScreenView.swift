import Combine
import SwiftUI

// MARK: - Now Playing

@MainActor
struct IpodNowPlayingScreen: View {
    @ObservedObject private var player = Player.shared
    @ObservedObject private var battery = BatteryMonitor.shared
    @Environment(\.ipodColors) private var colors

    var body: some View {
        GeometryReader { geo in
            let h = geo.size.height
            let statusH = h * 0.155
            let content = h - statusH
            let pad = geo.size.width * 0.06
            let song = player.current

            VStack(spacing: 0) {
                StatusBar(
                    title: "Now Playing",
                    playing: player.isPlaying,
                    battery: battery.level,
                    height: statusH
                )
                if let song = song {
                    nowPlayingBody(song: song, content: content, pad: pad)
                } else {
                    Text("Nothing playing")
                        .font(.system(size: content * 0.075))
                        .foregroundColor(colors.screenDim)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
        }
        .background(colors.screenBg)
    }

    private func nowPlayingBody(song: Song, content: CGFloat, pad: CGFloat) -> some View {
        let queue = player.queue
        let queuePosition = queue.firstIndex {
            $0.id == song.id && $0.videoId == song.videoId
        } ?? -1
        var modes: [String] = []
        if player.shuffled { modes.append("Shuffle") }
        if player.repeatMode != .off {
            modes.append("Repeat \(player.repeatMode.label)")
        }
        let progress: CGFloat = player.durationMs > 0
            ? CGFloat(min(max(player.positionMs / player.durationMs, 0), 1))
            : 0

        return VStack(spacing: 0) {
            Spacer().frame(height: content * 0.035)
            HStack(alignment: .top, spacing: 0) {
                ArtworkView(song: song, size: content * 0.52)
                Spacer().frame(width: content * 0.045)
                VStack(alignment: .leading, spacing: 0) {
                    Text(song.title)
                        .font(.system(size: content * 0.072, weight: .semibold))
                        .foregroundColor(colors.screenText)
                        .lineLimit(3)
                        .truncationMode(.tail)
                        .lineSpacing(content * 0.010)
                    Spacer().frame(height: content * 0.02)
                    Text(song.artist)
                        .font(.system(size: content * 0.056))
                        .foregroundColor(colors.screenDim)
                        .lineLimit(1)
                        .truncationMode(.tail)
                    Text(song.album)
                        .font(.system(size: content * 0.05))
                        .foregroundColor(colors.screenDim.opacity(0.75))
                        .lineLimit(1)
                        .truncationMode(.tail)
                    if queuePosition >= 0 && !queue.isEmpty {
                        Text("\(queuePosition + 1) of \(queue.count)")
                            .font(.system(size: content * 0.044))
                            .foregroundColor(colors.screenDim.opacity(0.65))
                    }
                    if player.isLoading {
                        Spacer().frame(height: content * 0.015)
                        Text("Loading from YouTube Music…")
                            .font(.system(size: content * 0.045))
                            .foregroundColor(colors.selectBottom)
                    }
                    if !modes.isEmpty {
                        Spacer().frame(height: content * 0.02)
                        Text(modes.joined(separator: " · "))
                            .font(.system(size: content * 0.044))
                            .foregroundColor(colors.screenDim.opacity(0.65))
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.top, content * 0.004)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            Spacer(minLength: 0)

            ProgressBar(progress: progress, content: content)
            HStack {
                Text(formatTime(player.positionMs))
                    .font(.system(size: content * 0.045))
                    .foregroundColor(colors.screenDim)
                Spacer()
                Text(formatTime(player.durationMs))
                    .font(.system(size: content * 0.045))
                    .foregroundColor(colors.screenDim)
            }
            .padding(.top, content * 0.012)
            Spacer().frame(height: content * 0.04)
        }
        .padding(.horizontal, pad)
    }
}

private struct ProgressBar: View {
    let progress: CGFloat
    let content: CGFloat

    var body: some View {
        Canvas { context, size in
            let trackH = size.height * 0.34
            let top = (size.height - trackH) / 2
            let radius = trackH / 2
            let trackRect = CGRect(x: 0, y: top, width: size.width, height: trackH)
            context.fill(
                Path(roundedRect: trackRect, cornerRadius: radius),
                with: .color(Color(argb: 0x33000000))
            )
            let fillW = size.width * progress
            if fillW > trackH {
                let fillRect = CGRect(x: 0, y: top, width: fillW, height: trackH)
                context.fill(
                    Path(roundedRect: fillRect, cornerRadius: radius),
                    with: .color(Color(argb: 0xFF3C66BF))
                )
            }
            let inset = trackH / 2
            let headX = min(max(size.width * progress, inset), size.width - inset)
            let headR = size.height * 0.28
            context.fill(
                Path(ellipseIn: CGRect(
                    x: headX - headR,
                    y: size.height / 2 - headR,
                    width: headR * 2,
                    height: headR * 2
                )),
                with: .color(Color(argb: 0xFF20345E))
            )
        }
        .frame(maxWidth: .infinity)
        .frame(height: content * 0.035)
    }
}

// MARK: - Text input screen with in-app keyboard

@MainActor
struct IpodInputScreen: View {
    let title: String
    let value: String
    let placeholder: String
    let hint: String
    var busyMessage: String? = nil
    let keyboardVisible: Bool
    let shift: Bool
    let symbols: Bool
    let rows: [MenuRow]
    let selectedIndex: Int
    let onValueChange: (String) -> Void
    let onBackspace: () -> Void
    let onToggleShift: () -> Void
    let onToggleSymbols: () -> Void
    let onShowKeyboard: () -> Void
    let onDone: () -> Void

    @ObservedObject private var battery = BatteryMonitor.shared
    @ObservedObject private var player = Player.shared
    @Environment(\.ipodColors) private var colors

    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            let statusH = h * 0.155
            let fieldAreaH = h * 0.235
            let keyboardH = h - statusH - fieldAreaH

            VStack(spacing: 0) {
                StatusBar(
                    title: title,
                    playing: player.isPlaying,
                    battery: battery.level,
                    height: statusH
                )
                fieldArea(w: w, fieldAreaH: fieldAreaH)
                    .frame(width: w, height: fieldAreaH)

                if keyboardVisible {
                    InAppKeyboard(
                        shift: shift,
                        symbols: symbols,
                        onKey: { onValueChange(value + $0) },
                        onBackspace: onBackspace,
                        onToggleShift: onToggleShift,
                        onToggleSymbols: onToggleSymbols,
                        onSpace: { onValueChange(value + " ") },
                        onDone: onDone
                    )
                    .frame(width: w, height: keyboardH)
                } else {
                    let visible = min(rows.count, 4)
                    let rowH = visible > 0 ? keyboardH / CGFloat(visible) : keyboardH
                    VStack(spacing: 0) {
                        ForEach(0..<visible, id: \.self) { index in
                            MenuRowView(
                                row: rows[index],
                                selected: index == selectedIndex,
                                rowHeight: rowH
                            )
                        }
                        Spacer(minLength: 0)
                    }
                    .frame(width: w, height: keyboardH, alignment: .top)
                }
            }
            .frame(width: w, height: h, alignment: .top)
        }
        .background(colors.screenBg)
    }

    private func fieldArea(w: CGFloat, fieldAreaH: CGFloat) -> some View {
        let fieldH = fieldAreaH * 0.54
        let shape = RoundedRectangle(cornerRadius: fieldH * 0.20, style: .continuous)
        let fontSize = fieldH * 0.42
        return VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 0) {
                if value.isEmpty {
                    Text(placeholder)
                        .font(.system(size: fontSize))
                        .foregroundColor(colors.screenDim.opacity(0.75))
                        .lineLimit(1)
                } else {
                    let shown = value.count > 34 ? "…" + String(value.suffix(33)) : value
                    Text(shown)
                        .font(.system(size: fontSize, weight: .medium))
                        .foregroundColor(colors.screenText)
                        .lineLimit(1)
                    if keyboardVisible {
                        Text("|")
                            .font(.system(size: fontSize, weight: .medium))
                            .foregroundColor(colors.selectBottom)
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, fieldH * 0.22)
            .frame(maxWidth: .infinity)
            .frame(height: fieldH)
            .background(
                shape.fill(colors.divider)
            )
            .overlay(
                shape.stroke(colors.selectBottom.opacity(0.55), lineWidth: 1)
            )
            .contentShape(shape)
            .onTapGesture { onShowKeyboard() }

            Spacer().frame(height: fieldAreaH * 0.08)

            if let busyMessage = busyMessage {
                HStack(spacing: fieldAreaH * 0.06) {
                    ProgressView()
                        .tint(colors.selectBottom)
                        .scaleEffect(max(fieldAreaH * 0.22 / 30.0, 0.7))
                        .frame(width: fieldAreaH * 0.22, height: fieldAreaH * 0.22)
                    Text(busyMessage)
                        .font(.system(size: fieldAreaH * 0.15, weight: .medium))
                        .foregroundColor(colors.selectBottom)
                        .lineLimit(1)
                        .truncationMode(.tail)
                }
            } else {
                Text(hint)
                    .font(.system(size: fieldAreaH * 0.15))
                    .foregroundColor(colors.screenDim)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, w * 0.045)
        .padding(.vertical, fieldAreaH * 0.06)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}

@MainActor
struct InAppKeyboard: View {
    let shift: Bool
    let symbols: Bool
    let onKey: (String) -> Void
    let onBackspace: () -> Void
    let onToggleShift: () -> Void
    let onToggleSymbols: () -> Void
    let onSpace: () -> Void
    let onDone: () -> Void

    private var gap: CGFloat { 4 }

    var body: some View {
        GeometryReader { geo in
            let rowH = (geo.size.height - gap * 5) / 4
            let rowWidth = geo.size.width - 10
            let small = rowH * 0.33
            let normal = rowH * 0.46

            VStack(spacing: gap) {
                if !symbols {
                    keyRow(
                        [
                            ("q", 1), ("w", 1), ("e", 1), ("r", 1), ("t", 1),
                            ("y", 1), ("u", 1), ("i", 1), ("o", 1), ("p", 1),
                        ].map { (letter($0.0), $0.1) },
                        rowWidth: rowWidth, rowH: rowH, fontSize: normal
                    )
                    keyRow(
                        [
                            ("a", 1), ("s", 1), ("d", 1), ("f", 1), ("g", 1),
                            ("h", 1), ("j", 1), ("k", 1), ("l", 1),
                        ].map { (letter($0.0), $0.1) },
                        rowWidth: rowWidth, rowH: rowH, fontSize: normal
                    )
                    HStack(spacing: gap) {
                        IpodKey(title: "Shift", weight: 1.4, totalWeight: 9.9, available: rowWidth - gap * 9, rowHeight: rowH, active: shift, fontSize: small, onClick: onToggleShift)
                        ForEach(["z", "x", "c", "v", "b", "n", "m"], id: \.self) { ch in
                            IpodKey(title: letter(ch), weight: 1, totalWeight: 9.9, available: rowWidth - gap * 9, rowHeight: rowH, fontSize: normal) { onKey(letter(ch)) }
                        }
                        IpodKey(title: "DEL", weight: 1.5, totalWeight: 9.9, available: rowWidth - gap * 9, rowHeight: rowH, fontSize: small, onClick: onBackspace)
                    }
                    bottomRow(rowWidth: rowWidth, rowH: rowH, fontSize: small, left: "123", leftAction: onToggleSymbols)
                } else {
                    keyRow(
                        ["1", "2", "3", "4", "5", "6", "7", "8", "9", "0"].map { ($0, 1) },
                        rowWidth: rowWidth, rowH: rowH, fontSize: normal
                    )
                    keyRow(
                        ["-", "_", "=", "+", "/", ":", ";", "?", "!", "'"].map { ($0, 1) },
                        rowWidth: rowWidth, rowH: rowH, fontSize: normal
                    )
                    HStack(spacing: gap) {
                        IpodKey(title: "DEL", weight: 1.5, totalWeight: 9.5, available: rowWidth - gap * 8, rowHeight: rowH, fontSize: small, onClick: onBackspace)
                        ForEach([".", ",", "@", "#", "$", "%", "&", "*"], id: \.self) { ch in
                            IpodKey(title: ch, weight: 1, totalWeight: 9.5, available: rowWidth - gap * 8, rowHeight: rowH, fontSize: normal) { onKey(ch) }
                        }
                    }
                    bottomRow(rowWidth: rowWidth, rowH: rowH, fontSize: small, left: "ABC", leftAction: onToggleSymbols)
                }
            }
            .padding(.horizontal, 5)
            .padding(.vertical, 4)
        }
    }

    private func letter(_ ch: String) -> String {
        shift ? ch.uppercased() : ch
    }

    private func keyRow(
        _ keys: [(String, CGFloat)],
        rowWidth: CGFloat,
        rowH: CGFloat,
        fontSize: CGFloat
    ) -> some View {
        let total = keys.reduce(CGFloat(0)) { $0 + $1.1 }
        let available = rowWidth - gap * CGFloat(keys.count - 1)
        return HStack(spacing: gap) {
            ForEach(Array(keys.enumerated()), id: \.offset) { _, item in
                IpodKey(
                    title: item.0,
                    weight: item.1,
                    totalWeight: total,
                    available: available,
                    rowHeight: rowH,
                    fontSize: fontSize,
                    onClick: { onKey(item.0) }
                )
            }
        }
    }

    private func bottomRow(
        rowWidth: CGFloat,
        rowH: CGFloat,
        fontSize: CGFloat,
        left: String,
        leftAction: @escaping () -> Void
    ) -> some View {
        let total: CGFloat = 1.4 + 5.2 + 2.0
        let available = rowWidth - gap * 2
        return HStack(spacing: gap) {
            IpodKey(title: left, weight: 1.4, totalWeight: total, available: available, rowHeight: rowH, fontSize: fontSize, onClick: leftAction)
            IpodKey(title: "space", weight: 5.2, totalWeight: total, available: available, rowHeight: rowH, fontSize: fontSize, onClick: onSpace)
            IpodKey(title: "Done", weight: 2.0, totalWeight: total, available: available, rowHeight: rowH, primary: true, fontSize: fontSize, onClick: onDone)
        }
    }
}

@MainActor
struct IpodKey: View {
    let title: String
    let weight: CGFloat
    let totalWeight: CGFloat
    let available: CGFloat
    let rowHeight: CGFloat
    var primary: Bool = false
    var active: Bool = false
    var fontSize: CGFloat? = nil
    let onClick: () -> Void
    @Environment(\.ipodColors) private var colors

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: rowHeight * 0.22, style: .continuous)
        let background: Color = primary
            ? colors.selectBottom
            : (active ? colors.selectTop : colors.divider)
        let foreground: Color = (primary || active) ? colors.selectText : colors.screenText
        let width = max(available * weight / totalWeight, 1)

        Button(action: {
            WheelSound.shared.play()
            WheelHaptics.tick()
            onClick()
        }) {
            Text(title)
                .font(.system(size: fontSize ?? rowHeight * 0.46, weight: .medium))
                .foregroundColor(foreground)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .frame(width: width, height: rowHeight)
                .background(shape.fill(background))
        }
        .buttonStyle(.plain)
    }
}
