import AVFoundation
import MediaPlayer
import SwiftUI
import UIKit

// MARK: - System volume (wheel on Now Playing)

/// Adjusts the device's output volume through a hidden MPVolumeView, matching
/// the wheel-to-volume behaviour on Android.
@MainActor
final class SystemVolume {
    static let shared = SystemVolume()
    private weak var volumeView: MPVolumeView?

    func attach(_ view: MPVolumeView) {
        volumeView = view
    }

    func step(_ delta: Float) {
        guard let view = volumeView else { return }
        guard let slider = view.subviews.compactMap({ $0 as? UISlider }).first else {
            return
        }
        slider.value = min(max(slider.value + delta, 0), 1)
        slider.sendActions(for: .touchUpInside)
    }
}

@MainActor
private struct VolumeHost: UIViewRepresentable {
    func makeUIView(context: Context) -> MPVolumeView {
        let view = MPVolumeView(frame: CGRect(x: -200, y: -200, width: 120, height: 30))
        view.showsRouteButton = false
        view.showsVolumeSlider = true
        SystemVolume.shared.attach(view)
        return view
    }

    func updateUIView(_ uiView: MPVolumeView, context: Context) {}
}

// MARK: - iPod body

/// Draws the iPod casing, screen bezel and wheel area. The screen's content
/// and the wheel are supplied by the root view so this stays pure layout.
struct IpodBody<ScreenContent: View, WheelContent: View>: View {
    let fillScreen: Bool
    let screenScale: CGFloat
    let screenContent: () -> ScreenContent
    let wheelContent: (CGFloat) -> WheelContent
    @Environment(\.ipodColors) private var colors

    init(
        fillScreen: Bool,
        screenScale: CGFloat,
        @ViewBuilder screenContent: @escaping () -> ScreenContent,
        @ViewBuilder wheelContent: @escaping (CGFloat) -> WheelContent
    ) {
        self.fillScreen = fillScreen
        self.screenScale = screenScale
        self.screenContent = screenContent
        self.wheelContent = wheelContent
    }

    var body: some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            let corner = w * 0.09
            let shape = RoundedRectangle(cornerRadius: corner, style: .continuous)

            let baseScreenHeight = fillScreen
                ? min(h * 0.405, w * 0.675)
                : h * 0.405
            let screenHeight = baseScreenHeight * screenScale
            let baseSide: CGFloat = fillScreen ? 0.055 : 0.075
            let sideFraction = min(max(baseSide - 0.11 * (screenScale - 1), 0.02), 0.10)
            let sidePad = w * sideFraction
            let wheelArea = h - screenHeight - h * 0.066
            let wheelSize = fillScreen
                ? min(w * 0.86, wheelArea * 0.82)
                : min(w * 0.795, wheelArea * 0.90)

            ZStack(alignment: .top) {
                shape
                    .fill(
                        LinearGradient(
                            stops: [
                                .init(color: colors.bodyTop, location: 0),
                                .init(color: colors.bodyMid, location: 0.55),
                                .init(color: colors.bodyBottom, location: 1),
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
                    .shadow(color: Color.black.opacity(0.45), radius: w * 0.03, y: w * 0.015)

                // Top glass highlight
                LinearGradient(
                    colors: [.clear, Color(argb: 0x88FFFFFF), .clear],
                    startPoint: .leading,
                    endPoint: .trailing
                )
                .frame(height: h * 0.0025)
                .frame(maxWidth: .infinity)

                VStack(spacing: 0) {
                    screenBox(w: w, screenHeight: screenHeight)
                    ZStack {
                        wheelContent(max(wheelSize, 1))
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .padding(.horizontal, sidePad)
                .padding(.vertical, h * 0.033)
            }
            .frame(width: w, height: h)
            .clipShape(shape)
        }
    }

    private func screenBox(w: CGFloat, screenHeight: CGFloat) -> some View {
        let bezelShape = RoundedRectangle(cornerRadius: w * 0.022, style: .continuous)
        let screenShape = RoundedRectangle(cornerRadius: w * 0.008, style: .continuous)
        return screenContent()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(colors.screenBg)
            .clipShape(screenShape)
            .padding(w * 0.013)
            .frame(maxWidth: .infinity)
            .frame(height: max(screenHeight, 1))
            .background(colors.bezel)
            .clipShape(bezelShape)
    }
}

// MARK: - Root view

@MainActor
struct IpodRootView: View {
    @StateObject private var model = IpodModel()
    @Environment(\.scenePhase) private var scenePhase
    @State private var volumeAccumulator: Double = 0

    var body: some View {
        let colors = model.palette
        let rows = model.buildRows(for: model.screen)
        let regions: SafeAreaRegions = model.immersive ? .all : []

        return ZStack {
            colors.backdrop
                .ignoresSafeArea()

            GeometryReader { geo in
                let padH: CGFloat = model.fullScreen ? 0 : 14
                let padV: CGFloat = model.fullScreen ? 0 : 10
                let availW = max(geo.size.width - padH * 2, 1)
                let availH = max(geo.size.height - padV * 2, 1)
                let deviceWidth = model.fullScreen
                    ? availW
                    : min(availW, availH * 0.60)
                let deviceHeight = model.fullScreen
                    ? availH
                    : deviceWidth / 0.60

                IpodBody(
                    fillScreen: model.fullScreen,
                    screenScale: model.screenSize.scale,
                    screenContent: {
                        screenContent(busy: model.youtubeBusy, rows: rows)
                    },
                    wheelContent: { baseWheelSize in
                        wheel(baseWheelSize: baseWheelSize, rows: rows)
                    }
                )
                .frame(width: max(deviceWidth, 1), height: max(deviceHeight, 1))
                .frame(width: geo.size.width, height: geo.size.height)
            }
            .ignoresSafeArea(regions)

            // Keeps a system volume slider available for the Now Playing wheel.
            VolumeHost()
                .frame(width: 120, height: 30)
                .opacity(0.001)
                .allowsHitTesting(false)
                .position(x: -300, y: -300)

            if let toast = model.toast {
                VStack {
                    Spacer()
                    Text(toast)
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(.white)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 10)
                        .background(
                            Capsule().fill(Color.black.opacity(0.82))
                        )
                        .padding(.bottom, 36)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .allowsHitTesting(false)
                .transition(.opacity)
            }

            if model.showTutorial {
                TutorialOverlay(onDone: { model.finishTutorial() })
                    .zIndex(10)
            }
        }
        .environment(\.ipodColors, colors)
        .statusBarHidden(model.immersive)
        .persistentSystemOverlays(model.immersive ? .hidden : .automatic)
        .animation(.easeInOut(duration: 0.2), value: model.toast)
        .onChange(of: rows.count) { newCount in
            model.clampRowIndex(rowCount: newCount)
        }
        .onChange(of: model.screen) { _ in
            model.clampRowIndex(rowCount: rows.count)
        }
        .task {
            model.onLaunch()
        }
        .onChange(of: scenePhase) { phase in
            if phase == .background {
                Diag.shared.markCleanExit()
            } else if phase == .active {
                model.refreshLibraryAccess()
            }
        }
        .sheet(isPresented: $model.showDiagnostics) {
            DiagnosticsView(onDismiss: { model.showDiagnostics = false })
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
                .environment(\.ipodColors, colors)
        }
        .fullScreenCover(isPresented: $model.showSignIn) {
            YouTubeSignInView(
                onSignedIn: { cookies in
                    model.showSignIn = false
                    model.didSignIn(cookies: cookies)
                },
                onCancel: {
                    model.showSignIn = false
                }
            )
        }
        .alert("Reset settings?", isPresented: $model.showResetDialog) {
            Button("Reset", role: .destructive) {
                model.resetSettings()
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text(
                "Device colour, screen theme, wheel options and playback " +
                    "settings return to their defaults. Your music and " +
                    "YouTube Music sign-in are not affected."
            )
        }
    }

    // MARK: - Screen

    @ViewBuilder
    private func screenContent(busy: String?, rows: [MenuRow]) -> some View {
        if let busy = busy, model.screen != .youTubeSearchInput {
            BusyScreen(title: titleFor(model.screen), message: busy)
        } else {
            switch model.screen {
            case .nowPlaying:
                IpodNowPlayingScreen()

            case .coverFlow:
                CoverFlowScreen(
                    albums: model.albums,
                    selectedIndex: model.entry.index,
                    style: model.coverFlowStyle
                )

            case .youTubeSearchInput:
                IpodInputScreen(
                    title: "Search",
                    value: model.searchQuery,
                    placeholder: "Song or artist",
                    hint: model.keyboardVisible
                        ? "Tap keys, then Done to pick Search."
                        : "Use the wheel to pick Search, or tap the field to type.",
                    busyMessage: busy,
                    keyboardVisible: model.keyboardVisible,
                    shift: model.keyboardShift,
                    symbols: model.keyboardSymbols,
                    rows: rows,
                    selectedIndex: model.entry.index,
                    onValueChange: { model.searchQuery = $0 },
                    onBackspace: { model.searchQuery = String(model.searchQuery.dropLast()) },
                    onToggleShift: { model.keyboardShift.toggle() },
                    onToggleSymbols: { model.keyboardSymbols.toggle() },
                    onShowKeyboard: { model.keyboardVisible = true },
                    onDone: { model.keyboardVisible = false }
                )

            case .youTubeImportInput:
                IpodInputScreen(
                    title: titleFor(model.screen),
                    value: model.importLink,
                    placeholder: "…/playlist?list=PL…",
                    hint: model.keyboardVisible
                        ? "Tap keys, then Done to pick Import."
                        : "Use the wheel to pick Import, or tap the field to type.",
                    keyboardVisible: model.keyboardVisible,
                    shift: model.keyboardShift,
                    symbols: model.keyboardSymbols,
                    rows: rows,
                    selectedIndex: model.entry.index,
                    onValueChange: { model.importLink = $0 },
                    onBackspace: { model.importLink = String(model.importLink.dropLast()) },
                    onToggleShift: { model.keyboardShift.toggle() },
                    onToggleSymbols: { model.keyboardSymbols.toggle() },
                    onShowKeyboard: { model.keyboardVisible = true },
                    onDone: { model.keyboardVisible = false }
                )

            case .youTubeApiKeyInput:
                IpodInputScreen(
                    title: titleFor(model.screen),
                    value: model.apiKeyDraft,
                    placeholder: "AIza…",
                    hint: model.keyboardVisible
                        ? "Tap keys, then Done to pick Save."
                        : "Use the wheel to pick Save, or tap the field to type.",
                    keyboardVisible: model.keyboardVisible,
                    shift: model.keyboardShift,
                    symbols: model.keyboardSymbols,
                    rows: rows,
                    selectedIndex: model.entry.index,
                    onValueChange: { model.apiKeyDraft = $0 },
                    onBackspace: { model.apiKeyDraft = String(model.apiKeyDraft.dropLast()) },
                    onToggleShift: { model.keyboardShift.toggle() },
                    onToggleSymbols: { model.keyboardSymbols.toggle() },
                    onShowKeyboard: { model.keyboardVisible = true },
                    onDone: { model.keyboardVisible = false }
                )

            default:
                MenuScreen(
                    title: titleFor(model.screen),
                    rows: rows,
                    selectedIndex: model.entry.index,
                    startIndex: model.entry.start,
                    splitScreen: model.splitScreen,
                    headerMessage: headerMessage,
                    headerFraction: 0.42
                )
            }
        }
    }

    private var headerMessage: String? {
        switch model.screen {
        case .youTubeRemoveConfirm(let playlist):
            return "\"\(playlist.title)\" will be removed from the iPod. " +
                "Nothing is deleted from YouTube."
        case .youTubeNotice(_, let message, _, _):
            return message
        default:
            return nil
        }
    }

    // MARK: - Wheel

    private func wheel(baseWheelSize: CGFloat, rows: [MenuRow]) -> some View {
        ClickWheel(
            size: baseWheelSize * model.wheelSize.scale,
            onTurn: { degrees in handleTurn(degrees: degrees) },
            onScroll: { steps in
                model.onScroll(steps, rowCount: rows.count)
            },
            onMenu: { model.goBack() },
            onSelect: { handleSelect(rows: rows) },
            onPrevious: {
                if model.player.current != nil { model.player.previous() }
            },
            onNext: {
                if model.player.current != nil { model.player.next() }
            },
            onPlayPause: { model.onPlayPause() },
            hapticsEnabled: model.hapticsEnabled,
            tickDegrees: Double(model.wheelSensitivity.tickDegrees)
        )
    }

    private func handleTurn(degrees: Double) {
        guard model.screen == .nowPlaying else { return }
        volumeAccumulator += degrees
        while volumeAccumulator >= 14 {
            SystemVolume.shared.step(1.0 / 16.0)
            volumeAccumulator -= 14
        }
        while volumeAccumulator <= -14 {
            SystemVolume.shared.step(-1.0 / 16.0)
            volumeAccumulator += 14
        }
    }

    private func handleSelect(rows: [MenuRow]) {
        if model.screen == .coverFlow {
            let albums = model.albums
            let index = model.entry.index
            if albums.indices.contains(index) {
                model.open(.albumSongs(albums[index]))
            }
            return
        }
        if rows.indices.contains(model.entry.index) {
            rows[model.entry.index].onClick?()
        }
    }
}

// MARK: - App entry point

@main
struct IPodPlayerApp: App {
    var body: some Scene {
        WindowGroup {
            IpodRootView()
        }
    }
}
