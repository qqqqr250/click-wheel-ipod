import Foundation
import MediaPlayer

enum MusicLibrary {

    static func querySongs() -> [Song] {
        let items = MPMediaQuery.songs().items ?? []
        var songs: [Song] = []
        songs.reserveCapacity(items.count)

        for item in items {
            guard let url = item.assetURL else { continue }
            let durationSeconds = item.playbackDuration
            guard durationSeconds >= 3 else { continue }

            let rawTitle = item.title?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            let rawArtist = item.artist?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            let rawAlbum = item.albumTitle?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""

            let title = rawTitle.isEmpty ? "Unknown" : rawTitle
            let artist = rawArtist.isEmpty ? "Unknown Artist" : rawArtist
            let album = rawAlbum.isEmpty ? "Unknown Album" : rawAlbum

            songs.append(
                Song(
                    id: "local:\(item.persistentID)",
                    title: title,
                    artist: artist,
                    album: album,
                    durationMs: durationSeconds * 1000.0,
                    videoId: nil,
                    artworkUrl: nil,
                    playlistId: nil,
                    assetURL: url,
                    mediaItem: item
                )
            )
        }

        return songs.sorted { a, b in
            a.title.localizedCaseInsensitiveCompare(b.title) == .orderedAscending
        }
    }

    static func albums(from songs: [Song]) -> [Album] {
        var grouped: [String: [Song]] = [:]
        var order: [String] = []

        for song in songs {
            let key: String
            if let item = song.mediaItem {
                key = "album:\(item.albumPersistentID)"
            } else {
                key = "album:\(song.album)|\(song.artist)"
            }
            if grouped[key] == nil {
                grouped[key] = []
                order.append(key)
            }
            grouped[key]?.append(song)
        }

        var result: [Album] = []
        for key in order {
            guard let list = grouped[key], !list.isEmpty else { continue }
            let sorted = list.sorted {
                ($0.mediaItem?.albumTrackNumber ?? 0) < ($1.mediaItem?.albumTrackNumber ?? 0)
            }
            let first = sorted[0]
            result.append(
                Album(
                    id: key,
                    title: first.album,
                    artist: first.artist,
                    songs: sorted
                )
            )
        }

        return result.sorted { a, b in
            a.title.localizedCaseInsensitiveCompare(b.title) == .orderedAscending
        }
    }

    static func artists(from songs: [Song]) -> [String] {
        let unique = Set(songs.map { $0.artist })
        return unique.sorted { a, b in
            a.localizedCaseInsensitiveCompare(b) == .orderedAscending
        }
    }
}
