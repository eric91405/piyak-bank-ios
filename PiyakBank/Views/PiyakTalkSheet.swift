import SwiftUI

/// A short line to the chick. The words stay on this device and are not saved;
/// the keyboard's microphone works for speaking instead of typing.
struct PiyakTalkSheet: View {
    let onSend: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @FocusState private var focused: Bool
    /// One fixed height: with a second, larger detent iOS grows the sheet to full
    /// screen as soon as the keyboard appears. Scales with the text size.
    @ScaledMetric(relativeTo: .body) private var height: CGFloat = 250

    private var words: String { text.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 16) {
                HStack(spacing: 10) {
                    TextField("예: 춤춰 줘, 오늘 힘들었어", text: $text)
                        .focused($focused)
                        .submitLabel(.send)
                        .onSubmit { if !words.isEmpty { onSend(words) } }
                        .padding(.horizontal, 14).padding(.vertical, 12)
                        .background(PB.C.surface, in: RoundedRectangle(cornerRadius: 14))
                        .onChange(of: text) { _, value in
                            if value.count > PiyakTalk.maxLength { text = String(value.prefix(PiyakTalk.maxLength)) }
                        }
                    Button { onSend(words) } label: {
                        Image(systemName: "arrow.up.circle.fill")
                            .font(.system(size: 34)).foregroundStyle(words.isEmpty ? PB.C.secondary : PB.C.accent)
                    }
                    .disabled(words.isEmpty)
                    .accessibilityLabel("보내기")
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(PiyakTalk.suggestions, id: \.self) { suggestion in
                            Button(suggestion) { onSend(suggestion) }
                                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                                .foregroundStyle(PB.C.ink)
                                .padding(.horizontal, 14).padding(.vertical, 9)
                                .background(PB.C.brandYellow.opacity(0.55), in: Capsule())
                        }
                    }
                }
                Text("말은 이 기기 안의 Apple Intelligence로만 이해하고 저장하지 않아요.")
                    .font(.caption).foregroundStyle(PB.C.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20).padding(.top, 8)
            .background(PB.C.bg.ignoresSafeArea())
            .navigationTitle("삐약이에게 말 걸기").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("닫기") { dismiss() } } }
        }
        .presentationDetents([.height(height)])
        .presentationDragIndicator(.visible)
        .onAppear {
            focused = true
            PiyakTalkModel.prewarm()
        }
    }
}
