import Combine
import SwiftUI

/// The classic Cover Flow carousel of album artwork.
@MainActor
struct CoverFlowScreen: View {
    let albums: [Album]
    let selectedIndex: Int
    let style: CoverFlowStyle
    @ObservedObject private var player = Player.shared
    @ObservedObject private var battery = BatteryMonitor.shared
    @Environment(\.ipodColors) private var colors

    @State private var animatedIndex: CGFloat = 0

    private var big: Bool { style == .big }

    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            let statusH = h * 0.155
            let contentH = h - statusH

            VStack(spacing: 0) {
                StatusBar(
                    title: "Cover Flow",
                    playing: player.isPlaying,
                    battery: battery.level,
                    height: statusH
                )
                if albums.isEmpty {
                    Text("No albums found")
                        .font(.system(size: contentH * 0.065))
                        .foregroundColor(colors.screenDim)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    let selected = min(max(selectedIndex, 0), albums.count - 1)
                    let album = albums[selected]
                    let carouselH = contentH * (big ? 0.73 : 0.67)
                    let cover = big
                        ? min(w * 0.62, carouselH * 0.90)
                        : min(w * 0.42, carouselH * 0.82)
                    let reach: CGFloat = big ? 1.7 : 2.3

                    ZStack {
                        ForEach(orderedIndices(reach: reach), id: \.self) { index in
                            CoverFlowItem(
                                album: albums[index],
                                distance: CGFloat(index) - animatedIndex,
                                cover: cover,
                                big: big
                            )
                        }
                    }
                    .frame(width: w, height: carouselH)
                    .clipped()

                    VStack(spacing: 0) {
                        Text(album.title)
                            .font(.system(size: contentH * 0.055, weight: .semibold))
                            .foregroundColor(colors.screenText)
                            .lineLimit(1)
                            .truncationMode(.tail)
                            .multilineTextAlignment(.center)
                        Text(album.artist)
                            .font(.system(size: contentH * 0.042))
                            .foregroundColor(colors.screenDim)
                            .lineLimit(1)
                            .truncationMode(.tail)
                            .multilineTextAlignment(.center)
                    }
                    .padding(.horizontal, w * 0.10)
                    .frame(maxWidth: .infinity, alignment: .top)
                    Spacer(minLength: 0)
                }
            }
            .frame(width: w, height: h, alignment: .top)
        }
        .background(colors.screenBg)
        .onAppear {
            animatedIndex = CGFloat(selectedIndex)
        }
        .onChange(of: selectedIndex) { value in
            withAnimation(.spring(response: 0.34, dampingFraction: 0.82)) {
                animatedIndex = CGFloat(value)
            }
        }
    }

    private func orderedIndices(reach: CGFloat) -> [Int] {
        albums.indices
            .filter { abs(CGFloat($0) - animatedIndex) <= reach }
            .sorted { abs(CGFloat($0) - animatedIndex) > abs(CGFloat($1) - animatedIndex) }
    }
}

@MainActor
private struct CoverFlowItem: View {
    let album: Album
    let distance: CGFloat
    let cover: CGFloat
    let big: Bool

    var body: some View {
        let away = abs(distance)
        let scale = min(max(1 - away * (big ? 0.17 : 0.13), 0.55), 1)
        let alpha = min(max(1 - away * 0.20, 0.26), 1)
        let rotation = min(max(-Double(distance) * (big ? 30 : 40), -58), 58)
        let translate = cover * (big ? 0.82 : 0.68) * distance
        let song = album.songs.first

        VStack(spacing: 0) {
            ArtworkView(song: song, size: cover)
            Spacer().frame(height: cover * 0.025)
            ReflectionView(song: song, size: cover)
        }
        .frame(width: cover, height: cover * 1.20, alignment: .top)
        .scaleEffect(scale)
        .opacity(alpha)
        .offset(x: translate)
        .rotation3DEffect(
            .degrees(rotation),
            axis: (x: 0, y: 1, z: 0),
            anchor: UnitPoint(x: 0.5, y: 0.42),
            perspective: 0.35
        )
    }
}
