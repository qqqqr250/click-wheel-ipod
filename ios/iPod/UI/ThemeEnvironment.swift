import SwiftUI

private struct IpodColorsKey: EnvironmentKey {
    static let defaultValue = IpodColors(deviceColor: .silver, theme: .light)
}

extension EnvironmentValues {
    var ipodColors: IpodColors {
        get { self[IpodColorsKey.self] }
        set { self[IpodColorsKey.self] = newValue }
    }
}
