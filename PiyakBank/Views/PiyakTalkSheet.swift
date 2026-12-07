import SwiftUI

/// A short line to the chick. The words stay on this device and are not saved;
/// the keyboard's microphone works for speaking instead of typing.
struct PiyakTalkSheet: View {
    let onSend: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @FocusState private var focused: Bool
    /// One height that fits the content: with a second, larger detent iOS grows the sheet
    /// to full screen as soon as the keyboard appears. It is where the content ends,
    /// measured from the sheet's top (the bar included), so nothing is left empty above
    /// the keyboard; until both are known, an estimate that scales with the text size.
    /// Both are read on screen, as the bar lives in its own hosting view: the difference
    /// stays the same wherever the sheet is.
    @ScaledMetric(relativeTo: .body) private var estimate: CGFloat = 270
    @State private var sheetTop: CGFloat?
    @State private var contentBottom: CGFloat?

    private var words: String { text.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var height: CGFloat {
        guard let sheetTop, let contentBottom, contentBottom - sheetTop > 120 else { return estimate }
        return (contentBottom - sheetTop).rounded(.up)
    }

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 14) {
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
                // Every suggestion in view, wrapping onto a second line rather than running
                // off the sheet's edge.
                ChipFlow(spacing: 8, lineSpacing: 10) {
                    ForEach(PiyakTalk.suggestions, id: \.self) { suggestion in
                        Button { onSend(suggestion) } label: {
                            Text(suggestion)
                                .font(PB.F.display(15, relativeTo: .subheadline))
                                .foregroundStyle(PB.C.ink)
                                .lineLimit(1)
                                .padding(.horizontal, 14).padding(.vertical, 8)
                                .sticker(PB.C.brandYellow, radius: 999, depth: 2, line: 2)
                        }
                        .buttonStyle(.plain)
                    }
                }
                Text("말은 이 기기 안의 Apple Intelligence로만 이해하고 저장하지 않아요.")
                    .font(.caption).foregroundStyle(PB.C.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            // Little at the bottom: the keyboard (iOS 26 and later) keeps a margin of its own.
            .padding(.horizontal, 20).padding(.top, 10).padding(.bottom, 4)
            .fixedSize(horizontal: false, vertical: true)
            .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { contentBottom = $0 }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .background(PB.C.bg.ignoresSafeArea())
            .navigationTitle("삐약이에게 말 걸기").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("닫기") { dismiss() } } }
        }
        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { sheetTop = $0 }
        .presentationDetents([.height(height)])
        .presentationDragIndicator(.visible)
        .onAppear {
            focused = true
            PiyakTalkModel.prewarm()
        }
    }
}

/// Chips laid out left to right, wrapping to a new line when the next one would not fit.
private struct ChipFlow: Layout {
    var spacing: CGFloat
    var lineSpacing: CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let rows = rows(for: subviews, width: proposal.width ?? .infinity)
        let width = rows.map(\.width).max() ?? 0
        let height = rows.map(\.height).reduce(0, +) + lineSpacing * CGFloat(max(rows.count - 1, 0))
        return CGSize(width: proposal.width ?? width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var y = bounds.minY
        for row in rows(for: subviews, width: bounds.width) {
            var x = bounds.minX
            for index in row.indices {
                let size = subviews[index].sizeThatFits(.unspecified)
                subviews[index].place(at: CGPoint(x: x, y: y + (row.height - size.height) / 2), proposal: .unspecified)
                x += size.width + spacing
            }
            y += row.height + lineSpacing
        }
    }

    private struct Row { var indices: [Int] = []; var width: CGFloat = 0; var height: CGFloat = 0 }

    private func rows(for subviews: Subviews, width: CGFloat) -> [Row] {
        var rows: [Row] = []
        var row = Row()
        for index in subviews.indices {
            let size = subviews[index].sizeThatFits(.unspecified)
            let needed = row.indices.isEmpty ? size.width : row.width + spacing + size.width
            if needed > width, !row.indices.isEmpty {
                rows.append(row)
                row = Row()
            }
            row.width = row.indices.isEmpty ? size.width : row.width + spacing + size.width
            row.height = max(row.height, size.height)
            row.indices.append(index)
        }
        if !row.indices.isEmpty { rows.append(row) }
        return rows
    }
}
