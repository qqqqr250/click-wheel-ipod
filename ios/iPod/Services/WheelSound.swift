import Foundation
import AVFoundation

/// Short mechanical tick for wheel steps and button presses. Mixed through
/// AVAudioPlayer so it never stops the music that is playing.
final class WheelSound {
    static let shared = WheelSound()

    var enabled = true

    private var player: AVAudioPlayer?

    private init() {
        guard let url = Bundle.main.url(forResource: "wheel_click", withExtension: "wav") else {
            Diag.shared.w("WheelSound", "click sample missing from bundle")
            return
        }
        do {
            let p = try AVAudioPlayer(contentsOf: url)
            p.volume = 0.6
            p.prepareToPlay()
            player = p
        } catch {
            Diag.shared.w("WheelSound", "click sample failed to load: \(error.localizedDescription)")
        }
    }

    func play() {
        guard enabled, let p = player else { return }
        p.stop()
        p.currentTime = 0
        p.play()
    }
}
