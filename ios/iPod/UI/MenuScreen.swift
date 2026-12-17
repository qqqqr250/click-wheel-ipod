import SwiftUI
import UIKit

// MARK: - Artwork

@MainActor
struct ArtworkView: View {
    let song: Song?
    let size: CGFloat
    @State private var image: UIImage?

    var body: some View {
        Group {
            if let image = image {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
                    .frame(width: size, height: size)
                    .clipped()
            } else {
                ZStack {
                    LinearGradient(
                        colors: [Color(argb: 0xFF3C4048), Color(argb: 0xFF22252B)],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    NoteGlyph(size: size * 0.28, color: Color(argb: 0xFF9BA1AC))
                }
            }
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: size * 0.05, style: .continuous))
        .task(id: song?.artworkKey ?? "none") {
            guard let song = song else {
                image = nil
                return
            }
            if image == nil || song.isRemote {
                image = await ArtworkCache.shared.load(song)
            }
        }
    }
}

@MainActor
struct ReflectionView: View {
    let song: Song?
    let size: CGFloat
    @State private var image: UIImage?
    @Environment(\.ipodColors) private var colors

    var body: some View {
        ZStack {
            if let image = image {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
                    .frame(width: size, height: size)
                    .scaleEffect(x: 1, y: -1)
                    .opacity(0.24)
                LinearGradient(
                    colors: [.clear, colors.screenBg],
                    startPoint: .top,
                    endPoint: .bottom
                )
            }
        }
        .frame(width: size, height: size * 0.18)
        .clipped()
        .clipShape(RoundedRectangle(cornerRadius: size * 0.02, style: .continuous))
        .task(id: song?.artworkKey ?? "none") {
            guard let song = song else {
                image = nil
                return
            }
            image = await ArtworkCache.shared.load(song)
        }
    }
}

// MARK: - Menu rows

struct MenuRowView: View {
    let row: MenuRow
    let selected: Bool
    let rowHeight: CGFloat
    var compact: Bool = false
    @Environment(\.ipodColors) private var colors

    var body: some View {
        ZStack(alignment: .bottom) {
            if selected {
                LinearGradient(
                    colors: [colors.selectTop, colors.selectBottom],
                    startPoint: .top,
                    endPoint: .bottom
                )
            } else {
                Rectangle()
                    .fill(colors.divider)
                    .frame(height: 1)
            }

            HStack(spacing: 0) {
                if let swatch = row.swatch {
                    Circle()
                        .fill(swatch)
                        .frame(width: rowHeight * 0.44, height: rowHeight * 0.44)
                        .overlay(
                            Circle().stroke(colors.screenDim.opacity(0.45), lineWidth: 1)
                        )
                    Spacer().frame(width: rowHeight * 0.22)
                }
                VStack(alignment: .leading, spacing: 0) {
                    Text(row.title)
                        .font(.system(size: rowHeight * 0.40, weight: .medium))
                        .foregroundColor(selected ? colors.selectText : colors.screenText)
                        .lineLimit(1)
                        .truncationMode(.tail)
                    if let subtitle = row.subtitle {
                        Text(subtitle)
                            .font(.system(size: rowHeight * 0.32))
                            .foregroundColor(
                                selected ? Color.white.opacity(0.80) : colors.screenDim
                            )
                            .lineLimit(1)
                            .truncationMode(.tail)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                if row.check {
                    CheckmarkView(
                        color: selected ? colors.selectText : colors.selectTop,
                        height: rowHeight * 0.36
                    )
                }
                if row.chevron {
                    ChevronView(
                        color: selected ? colors.selectText : colors.screenText,
                        height: rowHeight * 0.36
                    )
                }
            }
            .padding(.horizontal, rowHeight * (compact ? 0.28 : 0.45))
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .frame(maxWidth: .infinity)
        .frame(height: rowHeight)
        .clipped()
    }
}

// MARK: - Message header

struct MessageHeader: View {
    let message: String
    let height: CGFloat
    @Environment(\.ipodColors) private var colors

    var body: some View {
        ScrollView(.vertical, showsIndicators: false) {
            Text(message)
                .font(.system(size: height * 0.105))
                .foregroundColor(colors.screenDim)
                .lineSpacing(height * 0.05)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, height * 0.12)
                .padding(.vertical, height * 0.05)
        }
        .frame(maxWidth: .infinity)
        .frame(height: height)
    }
}

// MARK: - Preview pane

@MainActor
struct PreviewPane: View {
    let row: MenuRow?
    let colors: IpodColors
    @ObservedObject private var player = Player.shared
    @State private var artSongKey: String = ""
    @State private var artImage: UIImage?

    var body: some View {
        GeometryReader { geo in
            let paneW = geo.size.width
            let paneH = geo.size.height
            ZStack {
                LinearGradient(
                    colors: [
                        Color(argb: 0xFF4A566B),
                        Color(argb: 0xFF232A36),
                        Color(argb: 0xFF161B24),
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
                Rectangle()
                    .fill(Color.white.opacity(0.2))
                    .frame(height: 1)
                    .frame(maxHeight: .infinity, alignment: .top)

                if let row = row, let help = row.help {
                    helpContent(row: row, help: help, paneW: paneW, paneH: paneH)
                } else if let song = row?.art {
                    songContent(song: song, paneW: paneW, paneH: paneH)
                } else {
                    emptyContent(paneW: paneW, paneH: paneH)
                }
            }
        }
    }

    private func helpContent(row: MenuRow, help: String, paneW: CGFloat, paneH: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("SETTING")
                .font(.system(size: paneH * 0.038, weight: .medium))
                .foregroundColor(Color(argb: 0xFFAEB9CC))
            Spacer().frame(height: paneH * 0.018)
            Text(row.title)
                .font(.system(size: paneH * 0.085, weight: .semibold))
                .foregroundColor(.white)
                .lineLimit(3)
                .truncationMode(.tail)
                .fixedSize(horizontal: false, vertical: true)
            Spacer().frame(height: paneH * 0.022)
            Text(help)
                .font(.system(size: paneH * 0.058))
                .foregroundColor(Color.white.opacity(0.8))
                .lineSpacing(paneH * 0.014)
                .lineLimit(6)
                .truncationMode(.tail)
                .fixedSize(horizontal: false, vertical: true)
            if let subtitle = row.subtitle {
                Spacer().frame(height: paneH * 0.035)
                Text(subtitle)
                    .font(.system(size: paneH * 0.050, weight: .medium))
                    .foregroundColor(Color(argb: 0xFFD7E4FF))
                    .padding(.horizontal, paneW * 0.05)
                    .padding(.vertical, paneH * 0.010)
                    .background(
                        RoundedRectangle(cornerRadius: paneH * 0.012, style: .continuous)
                            .fill(Color.white.opacity(0.15))
                    )
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .padding(.horizontal, paneW * 0.08)
        .padding(.vertical, paneH * 0.055)
    }

    private func songContent(song: Song, paneW: CGFloat, paneH: CGFloat) -> some View {
        let art = min(paneW * 0.68, paneH * 0.52)
        return VStack(spacing: 0) {
            ArtworkView(song: song, size: art)
            Spacer().frame(height: paneH * 0.035)
            Text(song.title)
                .font(.system(size: paneH * 0.070, weight: .semibold))
                .foregroundColor(.white)
                .lineLimit(2)
                .multilineTextAlignment(.center)
                .truncationMode(.tail)
            Text(song.artist)
                .font(.system(size: paneH * 0.055))
                .foregroundColor(Color.white.opacity(0.70))
                .lineLimit(1)
                .multilineTextAlignment(.center)
        }
        .padding(.horizontal, paneW * 0.06)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func emptyContent(paneW: CGFloat, paneH: CGFloat) -> some View {
        let nowPlaying = player.current
        return VStack(spacing: 0) {
            NoteGlyph(
                size: min(paneW * 0.32, paneH * 0.22),
                color: Color.white.opacity(0.40)
            )
            Spacer().frame(height: paneH * 0.03)
            Text(nowPlaying == nil ? "iPod" : "Now Playing")
                .font(.system(size: paneH * 0.048, weight: .medium))
                .foregroundColor(Color.white.opacity(0.80))
            if let nowPlaying = nowPlaying {
                Text(nowPlaying.title)
                    .font(.system(size: paneH * 0.036))
                    .foregroundColor(Color.white.opacity(0.60))
                    .lineLimit(2)
                    .multilineTextAlignment(.center)
                    .truncationMode(.tail)
            }
        }
        .padding(.horizontal, paneW * 0.08)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

// MARK: - Menu screen

@MainActor
struct MenuScreen: View {
    let title: String
    let rows: [MenuRow]
    let selectedIndex: Int
    let startIndex: Int
    var splitScreen: Bool = false
    var headerMessage: String? = nil
    var headerFraction: CGFloat = 0.30
    @Environment(\.ipodColors) private var colors
    @ObservedObject private var battery = BatteryMonitor.shared
    @ObservedObject private var player = Player.shared

    private static let visibleRows = 6

    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            let statusH = h * 0.155
            let hasHeader = headerMessage != nil
            let headerH = hasHeader ? h * headerFraction : 0
            let visibleRows = hasHeader ? 4 : Self.visibleRows
            let rowH = max((h - statusH - headerH) / CGFloat(visibleRows), 1)
            let clampedStart = min(max(startIndex, 0), rows.count)
            let end = min(clampedStart + visibleRows, rows.count)
            let selectedRow: MenuRow? = rows.indices.contains(selectedIndex)
                ? rows[selectedIndex]
                : nil

            VStack(spacing: 0) {
                StatusBar(
                    title: title,
                    playing: player.isPlaying,
                    battery: battery.level,
                    height: statusH
                )
                if splitScreen {
                    HStack(spacing: 0) {
                        VStack(spacing: 0) {
                            if hasHeader, let message = headerMessage {
                                MessageHeader(message: message, height: headerH)
                            }
                            ForEach(clampedStart..<max(clampedStart, end), id: \.self) { index in
                                MenuRowView(
                                    row: rows[index],
                                    selected: index == selectedIndex,
                                    rowHeight: rowH,
                                    compact: true
                                )
                            }
                            Spacer(minLength: 0)
                        }
                        .frame(width: w * 1.28 / 2.28, height: max(h - statusH, 0), alignment: .top)
                        .background(colors.screenBg)

                        PreviewPane(row: selectedRow, colors: colors)
                            .frame(width: w * 1.0 / 2.28, height: max(h - statusH, 0))
                    }
                    .frame(width: w, height: max(h - statusH, 0), alignment: .topLeading)
                } else {
                    VStack(spacing: 0) {
                        if hasHeader, let message = headerMessage {
                            MessageHeader(message: message, height: headerH)
                        }
                        ForEach(clampedStart..<max(clampedStart, end), id: \.self) { index in
                            MenuRowView(
                                row: rows[index],
                                selected: index == selectedIndex,
                                rowHeight: rowH
                            )
                        }
                        Spacer(minLength: 0)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                }
            }
            .frame(width: w, height: h, alignment: .top)
        }
        .background(colors.screenBg)
    }
}

// MARK: - Busy screen

@MainActor
struct BusyScreen: View {
    let title: String
    let message: String
    @Environment(\.ipodColors) private var colors
    @ObservedObject private var battery = BatteryMonitor.shared
    @ObservedObject private var player = Player.shared

    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            let statusH = h * 0.155
            let spinner = min(w * 0.14, h * 0.20)
            VStack(spacing: 0) {
                StatusBar(
                    title: title,
                    playing: player.isPlaying,
                    battery: battery.level,
                    height: statusH
                )
                VStack(spacing: 0) {
                    ProgressView()
                        .progressViewStyle(.circular)
                        .tint(colors.selectBottom)
                        .scaleEffect(max(spinner / 24.0, 0.7))
                        .frame(width: spinner, height: spinner)
                    Spacer().frame(height: h * 0.05)
                    Text(message)
                        .font(.system(size: h * 0.062, weight: .medium))
                        .foregroundColor(colors.screenDim)
                        .multilineTextAlignment(.center)
                        .lineLimit(3)
                        .truncationMode(.tail)
                }
                .padding(.horizontal, w * 0.08)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(colors.screenBg)
    }
}
