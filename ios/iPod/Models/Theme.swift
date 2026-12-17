import SwiftUI

extension Color {
    init(argb: UInt32) {
        let a = Double((argb >> 24) & 0xFF) / 255.0
        let r = Double((argb >> 16) & 0xFF) / 255.0
        let g = Double((argb >> 8) & 0xFF) / 255.0
        let b = Double(argb & 0xFF) / 255.0
        self.init(red: r, green: g, blue: b, opacity: a)
    }
}

// MARK: - Appearance options

enum WheelSize: String, CaseIterable, Identifiable {
    case small, medium, large

    var id: String { rawValue }

    var label: String {
        switch self {
        case .small: return "Small"
        case .medium: return "Medium"
        case .large: return "Large"
        }
    }

    var scale: CGFloat {
        switch self {
        case .small: return 0.86
        case .medium: return 1.0
        case .large: return 1.07
        }
    }
}

enum ScreenSize: String, CaseIterable, Identifiable {
    case small, medium, large

    var id: String { rawValue }

    var label: String {
        switch self {
        case .small: return "Small"
        case .medium: return "Medium"
        case .large: return "Large"
        }
    }

    var scale: CGFloat {
        switch self {
        case .small: return 0.85
        case .medium: return 1.0
        case .large: return 1.18
        }
    }
}

enum WheelSensitivity: String, CaseIterable, Identifiable {
    case low, medium, high

    var id: String { rawValue }

    var label: String {
        switch self {
        case .low: return "Low"
        case .medium: return "Medium"
        case .high: return "High"
        }
    }

    var tickDegrees: CGFloat {
        switch self {
        case .low: return 27
        case .medium: return 20
        case .high: return 14
        }
    }
}

enum CoverFlowStyle: String, CaseIterable, Identifiable {
    case original, big

    var id: String { rawValue }

    var label: String {
        switch self {
        case .original: return "Original"
        case .big: return "Big"
        }
    }
}

enum DeviceColor: String, CaseIterable, Identifiable {
    case silver, black, blue, pink, green

    var id: String { rawValue }

    var label: String {
        switch self {
        case .silver: return "Silver"
        case .black: return "Black"
        case .blue: return "Blue"
        case .pink: return "Pink"
        case .green: return "Green"
        }
    }

    var swatch: Color {
        switch self {
        case .silver: return Color(argb: 0xFFD9DADF)
        case .black: return Color(argb: 0xFF292A2E)
        case .blue: return Color(argb: 0xFF7098BF)
        case .pink: return Color(argb: 0xFFD69AA9)
        case .green: return Color(argb: 0xFF91B9A0)
        }
    }
}

enum ScreenTheme: String, CaseIterable, Identifiable {
    case light, dark

    var id: String { rawValue }

    var label: String {
        switch self {
        case .light: return "Light"
        case .dark: return "Dark"
        }
    }
}

// MARK: - Palettes

struct IpodColors {
    let backdrop: Color
    let bodyTop: Color
    let bodyMid: Color
    let bodyBottom: Color
    let bodyEdge: Color

    let wheelLight: Color
    let wheelMid: Color
    let wheelDark: Color
    let wheelEdge: Color
    let wheelHighlight: Color
    let wheelGroove: Color
    let wheelLabel: Color
    let wheelCenterTop: Color
    let wheelCenterBottom: Color
    let wheelTouch: Color

    let bezel: Color

    let screenBg: Color
    let screenText: Color
    let screenDim: Color
    let screenStatus: Color

    let selectTop: Color
    let selectBottom: Color
    let selectText: Color
    let divider: Color

    init(deviceColor: DeviceColor, theme: ScreenTheme) {
        let body: BodyPalette
        switch deviceColor {
        case .silver:
            body = BodyPalette(
                backdrop: Color(argb: 0xFF121214),
                top: Color(argb: 0xFFF4F4F6),
                mid: Color(argb: 0xFFE4E4E8),
                bottom: Color(argb: 0xFFC4C4CA),
                wheelLight: Color(argb: 0xFFFCFCFD),
                wheelMid: Color(argb: 0xFFEDEDF0),
                wheelDark: Color(argb: 0xFFC8C8CF),
                wheelEdge: Color(argb: 0x1F000000),
                wheelHighlight: Color(argb: 0x30FFFFFF),
                wheelGroove: Color(argb: 0x16000000),
                wheelLabel: Color(argb: 0xFF74747A),
                centerTop: Color(argb: 0xFFFFFFFF),
                centerBottom: Color(argb: 0xFFF1F1F4),
                wheelTouch: Color(argb: 0x14000000),
                bezel: Color(argb: 0xFF0E0E10)
            )
        case .black:
            body = BodyPalette(
                backdrop: Color(argb: 0xFF08090B),
                top: Color(argb: 0xFF55565B),
                mid: Color(argb: 0xFF35363B),
                bottom: Color(argb: 0xFF191A1D),
                wheelLight: Color(argb: 0xFF67686D),
                wheelMid: Color(argb: 0xFF48494E),
                wheelDark: Color(argb: 0xFF2A2B2F),
                wheelEdge: Color(argb: 0x66000000),
                wheelHighlight: Color(argb: 0x24FFFFFF),
                wheelGroove: Color(argb: 0x33000000),
                wheelLabel: Color(argb: 0xFFE7E7EB),
                centerTop: Color(argb: 0xFF5B5C61),
                centerBottom: Color(argb: 0xFF3D3E43),
                wheelTouch: Color(argb: 0x22FFFFFF),
                bezel: Color(argb: 0xFF050506)
            )
        case .blue:
            body = BodyPalette(
                backdrop: Color(argb: 0xFF0C1218),
                top: Color(argb: 0xFFA9C7E2),
                mid: Color(argb: 0xFF7FA4C7),
                bottom: Color(argb: 0xFF587EA3),
                wheelLight: Color(argb: 0xFFF8FBFE),
                wheelMid: Color(argb: 0xFFE5EFF7),
                wheelDark: Color(argb: 0xFFC2D3E2),
                wheelEdge: Color(argb: 0x22000000),
                wheelHighlight: Color(argb: 0x38FFFFFF),
                wheelGroove: Color(argb: 0x18000000),
                wheelLabel: Color(argb: 0xFF5A7188),
                centerTop: Color(argb: 0xFFFFFFFF),
                centerBottom: Color(argb: 0xFFE9F1F8),
                wheelTouch: Color(argb: 0x14000000),
                bezel: Color(argb: 0xFF0B1219)
            )
        case .pink:
            body = BodyPalette(
                backdrop: Color(argb: 0xFF170C10),
                top: Color(argb: 0xFFF2C7D2),
                mid: Color(argb: 0xFFD99CAB),
                bottom: Color(argb: 0xFFB47485),
                wheelLight: Color(argb: 0xFFFFFAFB),
                wheelMid: Color(argb: 0xFFF7E8EC),
                wheelDark: Color(argb: 0xFFE1C7CF),
                wheelEdge: Color(argb: 0x22000000),
                wheelHighlight: Color(argb: 0x38FFFFFF),
                wheelGroove: Color(argb: 0x18000000),
                wheelLabel: Color(argb: 0xFF8F6470),
                centerTop: Color(argb: 0xFFFFFFFF),
                centerBottom: Color(argb: 0xFFF8EBEF),
                wheelTouch: Color(argb: 0x14000000),
                bezel: Color(argb: 0xFF170C10)
            )
        case .green:
            body = BodyPalette(
                backdrop: Color(argb: 0xFF0B140E),
                top: Color(argb: 0xFFC4E0CC),
                mid: Color(argb: 0xFF9DC4AB),
                bottom: Color(argb: 0xFF769B85),
                wheelLight: Color(argb: 0xFFF9FCFA),
                wheelMid: Color(argb: 0xFFE8F2EB),
                wheelDark: Color(argb: 0xFFCADDD1),
                wheelEdge: Color(argb: 0x22000000),
                wheelHighlight: Color(argb: 0x38FFFFFF),
                wheelGroove: Color(argb: 0x18000000),
                wheelLabel: Color(argb: 0xFF5F7D6B),
                centerTop: Color(argb: 0xFFFFFFFF),
                centerBottom: Color(argb: 0xFFEDF4EF),
                wheelTouch: Color(argb: 0x14000000),
                bezel: Color(argb: 0xFF0B140E)
            )
        }

        let screen: ScreenPalette
        switch theme {
        case .light:
            screen = ScreenPalette(
                bg: Color(argb: 0xFFE9EBEE),
                text: Color(argb: 0xFF17191D),
                dim: Color(argb: 0xFF4A4E55),
                status: Color(argb: 0xFF2A2D33),
                selectTop: Color(argb: 0xFF8AB1EC),
                selectBottom: Color(argb: 0xFF3C66BF),
                divider: Color(argb: 0x1F000000)
            )
        case .dark:
            screen = ScreenPalette(
                bg: Color(argb: 0xFF111318),
                text: Color(argb: 0xFFF2F4F8),
                dim: Color(argb: 0xFF9BA1AB),
                status: Color(argb: 0xFFE7EAF0),
                selectTop: Color(argb: 0xFF557FCB),
                selectBottom: Color(argb: 0xFF29497F),
                divider: Color(argb: 0x26FFFFFF)
            )
        }

        self.backdrop = body.backdrop
        self.bodyTop = body.top
        self.bodyMid = body.mid
        self.bodyBottom = body.bottom
        self.bodyEdge = Color(argb: 0x33000000)
        self.wheelLight = body.wheelLight
        self.wheelMid = body.wheelMid
        self.wheelDark = body.wheelDark
        self.wheelEdge = body.wheelEdge
        self.wheelHighlight = body.wheelHighlight
        self.wheelGroove = body.wheelGroove
        self.wheelLabel = body.wheelLabel
        self.wheelCenterTop = body.centerTop
        self.wheelCenterBottom = body.centerBottom
        self.wheelTouch = body.wheelTouch
        self.bezel = body.bezel
        self.screenBg = screen.bg
        self.screenText = screen.text
        self.screenDim = screen.dim
        self.screenStatus = screen.status
        self.selectTop = screen.selectTop
        self.selectBottom = screen.selectBottom
        self.selectText = Color(argb: 0xFFFFFFFF)
        self.divider = screen.divider
    }
}

private struct BodyPalette {
    let backdrop: Color
    let top: Color
    let mid: Color
    let bottom: Color
    let wheelLight: Color
    let wheelMid: Color
    let wheelDark: Color
    let wheelEdge: Color
    let wheelHighlight: Color
    let wheelGroove: Color
    let wheelLabel: Color
    let centerTop: Color
    let centerBottom: Color
    let wheelTouch: Color
    let bezel: Color
}

private struct ScreenPalette {
    let bg: Color
    let text: Color
    let dim: Color
    let status: Color
    let selectTop: Color
    let selectBottom: Color
    let divider: Color
}
