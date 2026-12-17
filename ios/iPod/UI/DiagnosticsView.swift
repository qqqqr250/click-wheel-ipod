import SwiftUI

/// Shows the recent playback log inside the app with a system Share action.
struct DiagnosticsView: View {
    let onDismiss: () -> Void
    @Environment(\.ipodColors) private var colors

    private var report: String { Diag.shared.report() }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Playback Diagnostics")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundColor(colors.screenText)
                Spacer()
                Button("Close", action: onDismiss)
                    .font(.system(size: 15))
                    .foregroundColor(colors.screenDim)
            }
            ScrollView {
                Text(report)
                    .font(.system(size: 11, design: .monospaced))
                    .foregroundColor(colors.screenDim)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .textSelection(.enabled)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            HStack {
                Spacer()
                ShareLink(item: report) {
                    Text("Share")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(colors.selectBottom)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                }
            }
        }
        .padding(18)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(colors.screenBg.ignoresSafeArea())
    }
}
