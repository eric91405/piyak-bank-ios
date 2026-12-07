import SwiftUI
import Photos

/// A photo taken at the roof's photo spot, framed like a sticker print.
struct PiyakPhoto: Identifiable {
    let id = UUID()
    /// The framed print, ready to save or share.
    let print: UIImage

    /// Frames the scene's picture with the place and the day.
    @MainActor static func framed(_ picture: UIImage, place: PiyakPlace, date: Date = .now) -> PiyakPhoto? {
        let renderer = ImageRenderer(content: PiyakPhotoPrint(picture: picture, place: place, date: date))
        renderer.scale = 3
        guard let image = renderer.uiImage else { return nil }
        return PiyakPhoto(print: image)
    }
}

/// The print itself: the picture in a white sticker frame with a caption.
private struct PiyakPhotoPrint: View {
    let picture: UIImage
    let place: PiyakPlace
    let date: Date

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Image(uiImage: picture).resizable().scaledToFill()
                .frame(width: 320, height: 400).clipped()
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(PB.C.line, lineWidth: 2.5))
            HStack(alignment: .firstTextBaseline) {
                Text(place.title).font(PB.F.display(20, relativeTo: .title3)).foregroundStyle(PB.C.ink)
                Spacer()
                Text(date.formatted(.dateTime.year().month().day()))
                    .font(.footnote.weight(.semibold)).foregroundStyle(PB.C.ink.opacity(0.6)).monospacedDigit()
            }
            Text("삐약뱅크").font(PB.F.display(13, relativeTo: .caption)).foregroundStyle(Color(hex: 0xE3A82B))
        }
        .padding(16)
        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(.white))
        .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(PB.C.line, lineWidth: 3))
        .padding(10)
        .environment(\.colorScheme, .light)
    }
}

struct PiyakPhotoSheet: View {
    let photo: PiyakPhoto
    @Environment(\.dismiss) private var dismiss
    @State private var saved = false
    @State private var saving = false
    @State private var notice: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    Image(uiImage: photo.print).resizable().scaledToFit()
                        .frame(maxWidth: 360)
                        .accessibilityLabel("옥상 정원에서 찍은 삐약이 사진")
                    Text("사진은 저장하거나 공유할 때만 기기 밖으로 나가요.")
                        .font(.caption).foregroundStyle(PB.C.secondary).multilineTextAlignment(.center)
                }
                .padding(20).frame(maxWidth: .infinity)
            }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                VStack(spacing: 10) {
                    Button(saved ? "사진 앱에 저장했어요" : "사진 앱에 저장") { Task { await save() } }
                        .buttonStyle(GameButtonStyle()).disabled(saved || saving)
                    ShareLink(item: Image(uiImage: photo.print),
                              preview: SharePreview("삐약이 사진", image: Image(uiImage: photo.print))) {
                        Label("공유하기", systemImage: "square.and.arrow.up")
                            .font(PB.F.display(16, relativeTo: .headline)).foregroundStyle(PB.C.ink)
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .sticker(.white, radius: 16, depth: 2)
                    }
                }
                .padding(.horizontal, 20).padding(.top, 10).padding(.bottom, 8)
                .frame(maxWidth: 520).frame(maxWidth: .infinity)
                .background(PB.C.bg)
            }
            .background(PB.C.bg.ignoresSafeArea())
            .navigationTitle("찰칵! 삐약이 사진").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("닫기") { dismiss() } } }
            .alert("저장하지 못했어요", isPresented: Binding(get: { notice != nil }, set: { if !$0 { notice = nil } })) {
                Button("확인") { notice = nil }
            } message: { Text(notice ?? "") }
            .sensoryFeedback(.success, trigger: saved)
        }
        .presentationDetents([.large])
    }

    /// Adds the print to the photo library. Only add access is asked for; nothing is read.
    private func save() async {
        saving = true
        defer { saving = false }
        let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard status == .authorized || status == .limited else {
            notice = "사진 앱에 저장하려면 설정 > 삐약뱅크 > 사진에서 ‘사진 추가만’을 허용해 주세요. 공유하기로 다른 앱에 보낼 수도 있어요."
            return
        }
        let image = photo.print
        do {
            try await PHPhotoLibrary.shared().performChanges {
                PHAssetChangeRequest.creationRequestForAsset(from: image)
            }
            saved = true
        } catch {
            notice = "사진 앱에 저장하지 못했어요. 잠시 뒤 다시 해 보거나 공유하기를 써 주세요."
        }
    }
}
