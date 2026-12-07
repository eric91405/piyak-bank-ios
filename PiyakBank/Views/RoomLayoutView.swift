import SwiftUI

/// 가구 배치, on the furniture spot (갈 곳 → 큰 가구 자리): the room's fixed spots for the big
/// furniture, floor prop and wall decoration. Picking one moves them at once in the room above
/// the sheet. It is free.
struct RoomLayoutPicker: View {
    let room: PiyakPlace
    /// A new layout was picked.
    var onPick: () -> Void = {}
    @AppStorage(PiyakRooms.storageKey) private var stored = ""

    init(room: PiyakPlace, onPick: @escaping () -> Void = {}) { self.room = room; self.onPick = onPick }

    private var options: [PiyakRoomLayout] { PiyakRooms.layouts(for: room.rawValue) }
    private var current: PiyakRoomLayout { PiyakRooms.layout(for: room.rawValue, stored: stored) }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("놓는 자리", systemImage: "square.grid.3x3.square").font(PB.F.display(18, relativeTo: .headline))
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(options) { option in
                        let selected = option.id == current.id
                        Button {
                            guard !selected else { return }
                            stored = PiyakRooms.storing(option.id, for: room.rawValue, in: stored)
                            onPick()
                        } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                RoomLayoutMap(layout: option).frame(width: 112, height: 91)
                                HStack(spacing: 4) {
                                    Text(option.title).font(PB.F.display(15, relativeTo: .subheadline))
                                        .foregroundStyle(selected ? PB.C.ink : PB.C.textBrown)
                                    if selected {
                                        Image(systemName: "checkmark.circle.fill").font(.caption.weight(.bold)).foregroundStyle(PB.C.ink)
                                    }
                                }
                            }
                            .padding(10)
                            .sticker(selected ? PB.C.brandYellow : PB.C.surface, radius: 18, depth: selected ? 4 : 2)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel("\(option.title). \(option.summary)")
                        .accessibilityAddTraits(selected ? [.isButton, .isSelected] : .isButton)
                    }
                }
                .padding(.vertical, 4).padding(.horizontal, 2)
            }
            .scrollClipDisabled()
            legend
            Text("\(current.summary). 고르면 바로 바뀌고 포인트는 들지 않아요.")
                .font(.caption).foregroundStyle(PB.C.secondary).fixedSize(horizontal: false, vertical: true)
        }
        .sensoryFeedback(.selection, trigger: current.id)
    }

    private var legend: some View {
        HStack(spacing: 14) {
            legendItem(RoundedRectangle(cornerRadius: 3).fill(RoomLayoutMap.furniture), "큰 가구")
            legendItem(Circle().fill(RoomLayoutMap.prop), "바닥 소품")
            legendItem(Capsule().fill(RoomLayoutMap.wall), "벽 장식")
            if !current.fixtures.isEmpty {
                legendItem(RoundedRectangle(cornerRadius: 3).fill(RoomLayoutMap.fixture), room == .attic ? "망원경·상자" : "침대")
            }
        }
        .font(.caption2.bold()).foregroundStyle(PB.C.secondary)
        .accessibilityElement(children: .combine)
    }

    private func legendItem(_ mark: some View, _ title: String) -> some View {
        HStack(spacing: 5) {
            mark.frame(width: 12, height: 12)
            Text(title)
        }
    }
}

/// The room seen from above: back wall at the top, the left wall on the left, the open
/// front at the bottom.
struct RoomLayoutMap: View {
    let layout: PiyakRoomLayout
    static let furniture = Color(hex: 0x87C7B4)
    static let prop = Color(hex: 0xF2A9B5)
    static let wall = Color(hex: 0xE7B95A)
    static let fixture = Color(hex: 0xC6B7E6)

    var body: some View {
        Canvas { context, size in
            let sx = size.width / 4.8, sz = size.height / 3.9
            func point(_ x: Double, _ z: Double) -> CGPoint { CGPoint(x: (x + 2.4) * sx, y: (z + 1.95) * sz) }
            func rect(_ x: Double, _ z: Double, _ hx: Double, _ hz: Double) -> CGRect {
                let a = point(x - hx, z - hz), b = point(x + hx, z + hz)
                return CGRect(x: a.x, y: a.y, width: b.x - a.x, height: b.y - a.y)
            }
            let floor = Path(roundedRect: CGRect(origin: .zero, size: size), cornerRadius: 10)
            context.fill(floor, with: .color(Color(hex: layout.room == "attic" ? 0xE6C9A4 : 0xF6E7CF)))
            // Walls: back and left, thicker than the outline.
            context.fill(Path(CGRect(x: 0, y: 0, width: size.width, height: 5)), with: .color(Color(hex: 0xC9AE92)))
            context.fill(Path(CGRect(x: 0, y: 0, width: 5, height: size.height)), with: .color(Color(hex: 0xC9AE92)))
            // Door and windows.
            if layout.room == "attic" {
                // The hatch in the floor, front left.
                context.fill(Path(roundedRect: rect(-1.5, 1.35, 0.3, 0.36), cornerRadius: 2), with: .color(Color(hex: 0xC59D73)))
            } else {
                context.fill(Path(rect(-2.33, 1.0, 0.1, 0.5)), with: .color(Color(hex: 0xE6B592)))
            }
            switch layout.room {
            case "bedroom": context.fill(Path(rect(-2.33, -1.0, 0.1, 0.55)), with: .color(Color(hex: 0xA9DDEE)))
            case "attic": context.fill(Path(ellipseIn: rect(PiyakRooms.atticWindow.x, -1.9, PiyakRooms.atticWindow.radius, 0.12)),
                                       with: .color(Color(hex: 0x5F6CA8)))
            default: context.fill(Path(rect(1.25, -1.9, 0.67, 0.1)), with: .color(Color(hex: 0xA9DDEE)))
            }
            for fixture in layout.fixtures {
                context.fill(Path(roundedRect: rect(fixture.x, fixture.z, fixture.halfX, fixture.halfZ), cornerRadius: 4),
                             with: .color(Self.fixture))
            }
            context.fill(Path(roundedRect: rect(layout.furniture.x, layout.furniture.z, 0.66, 0.4), cornerRadius: 4),
                         with: .color(Self.furniture))
            context.fill(Path(ellipseIn: rect(layout.prop.x, layout.prop.z, 0.34, 0.34)), with: .color(Self.prop))
            // The wall decoration sits on the back wall, or on the left wall when turned.
            let onLeft = abs(layout.wall.yaw) > 0.1
            let mark = onLeft ? CGRect(x: 1, y: point(0, layout.wall.z - 0.38).y, width: 7, height: 0.76 * sz)
                              : CGRect(x: point(layout.wall.x - 0.38, 0).x, y: 1, width: 0.76 * sx, height: 7)
            context.fill(Path(roundedRect: mark, cornerRadius: 3.5), with: .color(Self.wall))
            // The chick's usual spot.
            let home = point(PiyakActivityPlan.home.x, PiyakActivityPlan.home.z)
            context.fill(Path(ellipseIn: CGRect(x: home.x - 6, y: home.y - 6, width: 12, height: 12)), with: .color(PB.C.brandYellow))
            context.stroke(Path(ellipseIn: CGRect(x: home.x - 6, y: home.y - 6, width: 12, height: 12)), with: .color(PB.C.line), lineWidth: 1.5)
            context.stroke(floor, with: .color(PB.C.line), lineWidth: 2)
        }
        .accessibilityHidden(true)
    }
}
