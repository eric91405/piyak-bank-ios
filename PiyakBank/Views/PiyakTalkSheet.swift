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
                        .sticker(PB.C.surface, radius: 14, depth: 0, line: 2)
                        .onChange(of: text) { _, value in
                            if value.count > PiyakTalk.maxLength { text = String(value.prefix(PiyakTalk.maxLength)) }
                        }
                    // A round yellow sticker, faded until there is something to send.
                    Button { onSend(words) } label: {
                        Image(systemName: "arrow.up").font(.body.weight(.heavy)).foregroundStyle(PB.C.ink)
                            .frame(width: 44, height: 44)
                            .sticker(PB.C.brandYellow, radius: 22, depth: 2)
                            .opacity(words.isEmpty ? 0.45 : 1)
                    }
                    .buttonStyle(.plain)
                    .disabled(words.isEmpty)
                    .accessibilityLabel("보내기")
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(PiyakTalk.suggestions, id: \.self) { suggestion in
                            Button { onSend(suggestion) } label: {
                                Text(suggestion)
                                    .font(PB.F.display(15, relativeTo: .subheadline))
                                    .foregroundStyle(PB.C.ink)
                                    .padding(.horizontal, 14).padding(.vertical, 8)
                                    .sticker(PB.C.brandYellow, radius: 999, depth: 2, line: 2)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 3).padding(.horizontal, 1).padding(.trailing, 2)
                }
                .scrollClipDisabled()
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
