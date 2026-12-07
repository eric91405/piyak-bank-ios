import Foundation
#if canImport(FoundationModels)
import FoundationModels
#endif

/// Understands free-form words with Apple's on-device model, for phrases the
/// keyword match in `PiyakTalk` misses. Offered only on iOS 27 or later with
/// Apple Intelligence on and Korean supported (the same phones that have the new
/// Siri); everywhere else the home screen keeps tap-to-play only.
/// The text never leaves the device and is neither stored nor logged.
enum PiyakTalkModel {
    static var isAvailable: Bool {
        #if canImport(FoundationModels)
        #if DEBUG && targetEnvironment(simulator)
        // The installed simulator runtime is iOS 26; it borrows the Mac's model.
        if ProcessInfo.processInfo.arguments.contains("--piyak-talk"), #available(iOS 26.0, *) { return PiyakTalkEngine.ready }
        #endif
        if #available(iOS 27.0, *) { return PiyakTalkEngine.ready }
        #endif
        return false
    }

    /// Loads the model while the user is still typing.
    static func prewarm() {
        #if canImport(FoundationModels)
        guard isAvailable else { return }
        if #available(iOS 26.0, *) { PiyakTalkEngine.prewarm() }
        #endif
    }

    /// `nil` when unavailable, refused, timed out or not understood.
    static func choose(_ text: String) async -> PiyakTalkAction? {
        #if canImport(FoundationModels)
        guard isAvailable else { return nil }
        if #available(iOS 26.0, *) { return await PiyakTalkEngine.choose(text) }
        #endif
        return nil
    }
}

#if canImport(FoundationModels)
@available(iOS 26.0, *)
@Generable
private enum PiyakTalkKind: String {
    case greet, cheer, dance, read, water, stretch, lookAround, nap, comfort, unknown
}

@available(iOS 26.0, *)
@Generable
private struct PiyakTalkChoice {
    @Guide(description: "The single action that best answers the message")
    var action: PiyakTalkKind
}

@available(iOS 26.0, *)
private enum PiyakTalkEngine {
    static var ready: Bool {
        let model = SystemLanguageModel.default
        guard case .available = model.availability else { return false }
        return model.supportsLocale(Locale(identifier: "ko_KR"))
    }

    // Classification only: asking the model to also write the chick's line made
    // ordinary requests such as "책 읽어줘" trip the safety guardrails.
    static let instructions = """
    You pick how a small chick character in a work-log app reacts to what the user says. The user writes in Korean.
    Choose exactly one action:
    greet: hello, calling the chick, small talk
    cheer: praise, excitement, good news, asking for encouragement
    dance: play, sing, dance, bored, wants fun
    read: books, stories, studying
    water: watering or caring for plants, flowers, vegetables
    stretch: exercise, stretching, moving the body
    lookAround: asking what the chick is doing, exploring, walking around
    nap: sleepy, wants rest, good night
    comfort: tired from work, sad, stressed, upset, wants comfort
    unknown: anything else, including money, health, personal data or unrelated requests
    """

    static func prewarm() {
        LanguageModelSession(instructions: instructions).prewarm()
    }

    /// Debug builds only: what the model did, never what the user typed.
    private static func debugNote(_ note: String) {
        #if DEBUG
        print("[PiyakTalk]", note)
        #endif
    }

    static func choose(_ text: String) async -> PiyakTalkAction? {
        let prompt = String(text.prefix(PiyakTalk.maxLength))
        return await withTaskGroup(of: PiyakTalkAction?.self) { group in
            group.addTask {
                let session = LanguageModelSession(instructions: instructions)
                // The iOS 27 SDK (Swift 6.4) renamed `sampling:` to `samplingMode:`; CI still
                // builds with the iOS 26 SDK, which only has the old label.
                #if compiler(>=6.4)
                let options = GenerationOptions(samplingMode: .greedy)
                #else
                let options = GenerationOptions(sampling: .greedy)
                #endif
                do {
                    let response = try await session.respond(to: prompt, generating: PiyakTalkChoice.self,
                                                             options: options)
                    debugNote("chose \(response.content.action.rawValue)")
                    return PiyakTalkAction(rawValue: response.content.action.rawValue)
                } catch {
                    debugNote("failed: \(error)")
                    return nil
                }
            }
            // A slow first load must not leave the chick waiting: fall back after 3 s.
            group.addTask {
                try? await Task.sleep(nanoseconds: 3_000_000_000)
                if !Task.isCancelled { debugNote("timed out") }
                return nil
            }
            let first = await group.next() ?? nil
            group.cancelAll()
            return first
        }
    }
}
#endif
