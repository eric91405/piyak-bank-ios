import SwiftUI
import SwiftData
import SceneKit

struct DecorateView: View {
    /// One shelf per room or outfit slot, and one for every outdoor place's own props.
    enum Shelf: Hashable {
        case slot(DecorSlot), places
        static let all: [Shelf] = [.slot(.bodyFront), .slot(.headTop), .slot(.eyes), .slot(.neck), .places,
                                   .slot(.bg), .slot(.wallDeco), .slot(.bigFurniture), .slot(.floorProp), .slot(.rug)]
        var title: String { if case .slot(let slot) = self { slot.title } else { "바깥 장소" } }
        var symbol: String { if case .slot(let slot) = self { slot.symbol } else { "map.fill" } }
    }

    @EnvironmentObject private var session: SessionController
    @Query(sort: \CatalogItem.price) private var catalog: [CatalogItem]
    @Query private var transactions: [PointTransaction]
    @Query private var owned: [OwnedItem]
    @State private var shelf: Shelf = .slot(.bodyFront)
    @State private var onlyOwned = false
    @State private var selected: ItemPreview?
    private var balance: Int { transactions.filter { $0.kind != .legacy }.reduce(0) { $0 + $1.amount } }
    private var equipped: [String: String] {
        var map: [String: String] = [:]
        for item in owned { if let slot = item.equippedSlotRaw { map[slot] = item.catalogId } }
        return map
    }
    private var unlockedPlaces: Set<String> {
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("--piyak-open-places") { return Set(PlaceUnlock.prices.keys) }
        #endif
        return PlaceUnlock.unlocked(in: transactions)
    }
    private func items(in slot: DecorSlot?) -> [CatalogItem] {
        catalog.filter { $0.slot == slot && (!onlyOwned || owns($0.id)) }
    }
    private func owns(_ id: String) -> Bool { owned.contains { $0.catalogId == id } }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("취향을 하나씩 모아요").font(.subheadline).foregroundStyle(PB.C.secondary)
                            Text("삐약이의 작은 방").font(PB.F.display(26, relativeTo: .title2))
                        }
                        Spacer(minLength: 8)
                        PointBadge(amount: balance)
                    }
                    // The room on dotted mint paper, outlined like the home 3D panel.
                    CharacterComposite().frame(height: 260)
                        .background(DotPaper())
                        .stickerPanel(radius: 28)
                    HStack {
                        Label("꾸미기 상점", systemImage: "bag.fill").font(PB.F.display(19, relativeTo: .headline))
                        Spacer()
                        Toggle("보유만", isOn: $onlyOwned).font(.subheadline).fixedSize()
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(Shelf.all, id: \.self) { category in
                                let chosen = shelf == category
                                Button { shelf = category } label: {
                                    Label(category.title, systemImage: category.symbol)
                                        .font(PB.F.display(15, relativeTo: .subheadline))
                                        .padding(.horizontal, 14).padding(.vertical, 11)
                                        .foregroundStyle(chosen ? PB.C.ink : PB.C.textBrown)
                                        // The chosen category is a raised yellow sticker; the rest are outlined.
                                        .sticker(chosen ? PB.C.brandYellow : PB.C.surface, radius: 999,
                                                 depth: chosen ? 3 : 0, line: 2)
                                }.buttonStyle(.plain).accessibilityAddTraits(chosen ? .isSelected : [])
                            }
                        }
                        .padding(.vertical, 4).padding(.horizontal, 2)
                    }
                    .scrollClipDisabled()
                    switch shelf {
                    case .slot(let slot):
                        let list = items(in: slot)
                        if list.isEmpty { emptyShelf } else { grid(list, locked: false) }
                    case .places:
                        placeShelves
                    }
                    Text("포인트는 앱 안에서만 사용할 수 있어요. 실제 결제는 없어요.")
                        .font(.caption).foregroundStyle(PB.C.secondary).padding(.bottom, 10)
                }.padding(20).frame(maxWidth: 720).frame(maxWidth: .infinity)
            }
            .background(PB.C.bg.ignoresSafeArea()).foregroundStyle(PB.C.textBrown)
            .navigationTitle("꾸미기").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    NavigationLink { CollectionView() } label: { Label("도감", systemImage: "books.vertical.fill") }
                }
            }
            .sheet(item: $selected) { item in
                ItemDetailSheet(item: item, equipped: equipped, balance: balance, isOwned: owns(item.id),
                                placeOpen: item.place?.isOpen(unlockedPlaces) ?? true)
                    .environmentObject(session)
            }
        }
    }

    private var emptyShelf: some View {
        ContentUnavailableView("아직 비어 있어요", systemImage: "shippingbox",
                               description: Text("보유만 보기를 끄고 마음에 드는 아이템을 찾아보세요."))
    }

    /// Every outdoor place with its own props; a closed place shows what opening it brings.
    @ViewBuilder private var placeShelves: some View {
        let places = PiyakPlace.selectable.filter(\.isOutdoor)
        Text("장소마다 하나씩 놓을 수 있고, 그 장소에서만 보여요. 삐약이가 산책하다 들러 구경해요.")
            .font(.subheadline).foregroundStyle(PB.C.secondary).fixedSize(horizontal: false, vertical: true)
        if places.allSatisfy({ items(in: DecorSlot.placeProp($0.rawValue)).isEmpty }) {
            emptyShelf
        } else {
            ForEach(places) { place in
                let list = items(in: DecorSlot.placeProp(place.rawValue))
                let open = place.isOpen(unlockedPlaces)
                if !list.isEmpty {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 8) {
                            Label(place.title, systemImage: place.symbol).font(PB.F.display(18, relativeTo: .headline))
                            Spacer(minLength: 8)
                            if !open { Label("잠겨 있어요", systemImage: "lock.fill").labelStyle(.titleAndIcon).stickerTag(PB.C.lilac) }
                        }
                        if !open, let price = place.price {
                            Text("홈의 ‘삐약이가 지낼 곳’에서 \(price.points)로 열면 살 수 있어요.")
                                .font(.caption).foregroundStyle(PB.C.secondary).fixedSize(horizontal: false, vertical: true)
                        }
                        grid(list, locked: !open)
                    }
                }
            }
        }
    }

    private func grid(_ list: [CatalogItem], locked: Bool) -> some View {
        DecorGrid(list: list, equipped: equipped, owned: Set(owned.map(\.catalogId)), locked: locked) { selected = ItemPreview($0) }
    }
}

/// The shop's item cards: the picture, the name, and the price or where an owned item is.
struct DecorGrid: View {
    let list: [CatalogItem]
    let equipped: [String: String]
    let owned: Set<String>
    var locked = false
    let select: (CatalogItem) -> Void

    var body: some View {
        LazyVGrid(columns: [.init(.adaptive(minimum: 145), spacing: 14)], spacing: 14) {
            ForEach(list) { item in
                let wearing = equipped[item.slotRaw] == item.id
                let has = owned.contains(item.id)
                Button { select(item) } label: {
                    VStack(alignment: .leading, spacing: 8) {
                        Image("thumb_" + assetName(item.id)).resizable().scaledToFit()
                            .padding(4)
                            .frame(maxWidth: .infinity).frame(height: 122)
                            .opacity(locked && !has ? 0.55 : 1)
                            .sticker(PB.C.bg, radius: 16, depth: 0, line: 2)
                            .overlay(alignment: .topTrailing) {
                                if wearing {
                                    Image(systemName: "checkmark").font(.caption.weight(.black))
                                        .foregroundStyle(PB.C.ink)
                                        .frame(width: 26, height: 26)
                                        .background(Circle().fill(PB.C.brandYellow))
                                        .overlay(Circle().strokeBorder(PB.C.line, lineWidth: 2))
                                        .padding(7)
                                } else if locked && !has {
                                    Image(systemName: "lock.fill").font(.caption.weight(.bold))
                                        .foregroundStyle(PB.C.ink)
                                        .frame(width: 26, height: 26)
                                        .background(Circle().fill(PB.C.lilac))
                                        .overlay(Circle().strokeBorder(PB.C.line, lineWidth: 2))
                                        .padding(7)
                                }
                            }
                        Text(item.displayName).font(PB.F.display(16, relativeTo: .subheadline))
                        // Price, or where an owned item is: a small tag.
                        Text(has ? (wearing ? "함께하는 중" : "보관함에 있어요") : item.price.points)
                            .monospacedDigit()
                            .fixedSize(horizontal: false, vertical: true)
                            .stickerTag(has ? (wearing ? PB.C.mint : PB.C.lilac) : (locked ? PB.C.surface : PB.C.brandYellow))
                    }.padding(12).frame(maxWidth: .infinity, alignment: .leading)
                        .sticker(PB.C.surface, radius: 22, depth: 4)
                }.buttonStyle(.plain)
                    .accessibilityLabel("\(item.displayName), \(has ? "보유" : item.price.points)\(locked && !has ? ", 장소를 열어야 살 수 있어요" : ""). 미리 보기")
            }
        }
    }
}

/// Reset recreates catalog models. Keep display values alive safely while a sheet
/// is open; purchase/equip still resolve the current item and ownership by ID.
struct ItemPreview: Identifiable {
    let id: String
    let slot: DecorSlot
    let displayName: String
    let price: Int
    var slotRaw: String { slot.rawValue }
    /// The outdoor place an item belongs to, for a place's own prop.
    var place: PiyakPlace? { slot.outdoorPlace.flatMap(PiyakPlace.init(rawValue:)) }

    init(_ item: CatalogItem) {
        id = item.id
        slot = item.slot
        displayName = item.displayName
        price = item.price
    }
}

struct ItemDetailSheet: View {
    @EnvironmentObject private var session: SessionController
    @Environment(\.dismiss) private var dismiss
    let item: ItemPreview
    let equipped: [String: String]
    let balance: Int
    let isOwned: Bool
    /// False while the item's outdoor place is still closed: it is sold once the place is open.
    var placeOpen = true
    /// After a change is saved, just before the sheet closes: whether the item is now set out.
    var onDone: ((_ setOut: Bool) -> Void)?

    init(item: ItemPreview, equipped: [String: String], balance: Int, isOwned: Bool, placeOpen: Bool = true,
         onDone: ((_ setOut: Bool) -> Void)? = nil) {
        self.item = item; self.equipped = equipped; self.balance = balance; self.isOwned = isOwned
        self.placeOpen = placeOpen; self.onDone = onDone
    }
    @State private var error: String?
    @State private var confirmPurchase = false
    @State private var showWholeRoom = false
    @State private var showInPlace = false
    /// The place prop up close, drawn live so it stays sharp at the sheet's size.
    @State private var closeUp: SCNScene?
    @State private var inspectionYaw: Double = 0
    @State private var inspectionZoom: Double = 1
    @State private var inspectionResetID = 0
    private var wearable: Bool { [.bodyFront, .headTop, .eyes, .neck].contains(item.slot) }
    private var isEquipped: Bool { equipped[item.slotRaw] == item.id }
    private var preview: [String: String] {
        var map = equipped; map[item.slotRaw] = item.id; return map
    }
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 20) {
                    if let place = item.place {
                        placePreview(place)
                    } else {
                        CharacterComposite(showRoom: !wearable || showWholeRoom, preview: preview,
                                           allowsInspection: true, inspectionYaw: inspectionYaw,
                                           inspectionZoom: inspectionZoom, inspectionResetID: inspectionResetID)
                            .frame(height: 320)
                            .background(PB.C.lilac)
                            .stickerPanel(radius: 28)
                        inspectionControls
                        if wearable {
                            Picker("미리보기 범위", selection: $showWholeRoom) {
                                Text("가까이 보기").tag(false)
                                Text("방에서 보기").tag(true)
                            }.pickerStyle(.segmented)
                        }
                        Label("버튼으로 돌려 보세요. 드래그와 두 손가락 확대도 가능해요", systemImage: "hand.draw")
                            .font(.caption).foregroundStyle(PB.C.secondary)
                    }
                    VStack(spacing: 8) {
                        Text(item.displayName).font(PB.F.display(26, relativeTo: .title2))
                        Text(item.place.map { "\($0.title) 전용 소품 · 그곳에서만 보여요" } ?? "\(item.slot.title) · 미리 보는 중")
                            .font(.subheadline).foregroundStyle(PB.C.secondary).multilineTextAlignment(.center)
                    }
                    if isOwned {
                        Button(isEquipped ? "보관함에 넣기" : "함께하기") {
                            let putAway = isEquipped
                            action(setOut: !putAway) {
                                if putAway { try session.economy.unequip(slot: item.slot) }
                                else { try session.economy.equip(item.id) }
                            }
                        }.buttonStyle(GameButtonStyle()).disabled(isEquipped && item.slot == .bg)
                    } else {
                        // The price as a tilted yellow tag, like the point badge.
                        Text(item.price.points).font(PB.F.display(28, relativeTo: .title)).monospacedDigit()
                            .foregroundStyle(PB.C.ink)
                            .padding(.horizontal, 16).padding(.vertical, 6)
                            .sticker(PB.C.brandYellow, radius: 14)
                            .rotationEffect(.degrees(-2))
                        if let place = item.place, !placeOpen {
                            // A closed place's prop would never show, so it waits for the place.
                            Button("\(place.title)을 먼저 열어 주세요") {}
                                .buttonStyle(GameButtonStyle()).disabled(true)
                            Text("홈의 ‘삐약이가 지낼 곳’에서 \((place.price ?? 0).points)로 열면 살 수 있어요.")
                                .font(.caption).foregroundStyle(PB.C.secondary).multilineTextAlignment(.center)
                        } else {
                            Text(balance >= item.price ? "구매 후 남는 포인트: \((balance - item.price).points)" : "현재 보유 포인트: \(balance.points)")
                                .font(.subheadline).foregroundStyle(PB.C.secondary)
                            Button(balance >= item.price ? "포인트로 데려오기" : "\((item.price - balance).points) 더 필요해요") {
                                confirmPurchase = true
                            }.buttonStyle(GameButtonStyle()).disabled(balance < item.price)
                            Text("근무를 마치면 포인트를 받을 수 있어요. 현금 결제는 없어요.")
                                .font(.caption).foregroundStyle(PB.C.secondary)
                        }
                    }
                }.padding(20).frame(maxWidth: 600).frame(maxWidth: .infinity)
            }.background(PB.C.bg.ignoresSafeArea()).foregroundStyle(PB.C.textBrown)
                .navigationTitle("마음에 드나요?").navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("닫기") { dismiss() } } }
                .onChange(of: showWholeRoom) { _, _ in resetInspection() }
                .confirmationDialog("\(item.price.points)로 데려올까요?", isPresented: $confirmPurchase, titleVisibility: .visible) {
                    Button("구매하고 꾸미기") { action(setOut: true) { try session.economy.purchase(item.id, equip: true) } }
                }
                .alert("변경하지 못했어요", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
                    Button("확인") { error = nil }
                } message: { Text(error ?? "") }
        }
    }
    /// A place's own prop: the preview picture up close, or the place itself with the prop set out.
    @ViewBuilder private func placePreview(_ place: PiyakPlace) -> some View {
        Group {
            if showInPlace {
                CharacterComposite(showRoom: true, preview: preview, place: place, expanded: true)
                    .background(place.backdrop)
            } else if let closeUp {
                SceneView(scene: closeUp, pointOfView: closeUp.rootNode.childNodes.first { $0.camera != nil })
                    .accessibilityElement().accessibilityLabel(item.displayName)
            } else {
                Image("thumb_" + assetName(item.id)).resizable().scaledToFit()
                    .padding(28).frame(maxWidth: .infinity)
                    .background(PB.C.lilac)
                    .accessibilityLabel(item.displayName)
            }
        }
        .frame(height: 320)
        .stickerPanel(radius: 28)
        .task {
            guard closeUp == nil, let scene = PiyakScene.propScene(item.id) else { return }
            // The thumbnail's framing with room around it, on the panel's own colour.
            scene.background.contents = UIColor(PB.C.lilac)
            scene.rootNode.childNodes.first { $0.camera != nil }?.camera?.orthographicScale *= 1.2
            closeUp = scene
        }
        Picker("미리보기 범위", selection: $showInPlace) {
            Text("가까이 보기").tag(false)
            Text("\(place.title)에서 보기").tag(true)
        }.pickerStyle(.segmented)
    }

    private var inspectionControls: some View {
        HStack(spacing: 8) {
            inspectionButton("왼쪽으로 회전", symbol: "arrow.counterclockwise") { inspectionYaw -= .pi / 8 }
            inspectionButton("오른쪽으로 회전", symbol: "arrow.clockwise") { inspectionYaw += .pi / 8 }
            inspectionButton("축소", symbol: "minus.magnifyingglass") { inspectionZoom = max(0.7, inspectionZoom - 0.15) }
                .disabled(inspectionZoom <= 0.7001)
            inspectionButton("확대", symbol: "plus.magnifyingglass") { inspectionZoom = min(1.6, inspectionZoom + 0.15) }
                .disabled(inspectionZoom >= 1.5999)
            inspectionButton("원래대로", symbol: "arrow.uturn.backward") { resetInspection() }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("3D 미리보기 조절")
        .accessibilityValue("확대 \(Int((inspectionZoom * 100).rounded()))퍼센트")
    }
    private func inspectionButton(_ title: String, symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).font(.body.weight(.semibold))
                .frame(minWidth: 44, minHeight: 44)
                .sticker(PB.C.surface, radius: 14, depth: 2, line: 2)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
    }
    private func resetInspection() {
        inspectionYaw = 0
        inspectionZoom = 1
        inspectionResetID += 1
    }
    private func action(setOut: Bool, _ operation: () throws -> Void) {
        do {
            try operation()
            onDone?(setOut)
            dismiss()
        } catch { self.error = error.localizedDescription }
    }
}
