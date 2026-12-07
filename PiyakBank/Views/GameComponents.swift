import SwiftUI

/// The B-3 sticker look: a bright shape with a dark outline and a hard shadow
/// offset down and to the right, like a sticker on a toy box.
struct Sticker: ViewModifier {
    var fill: Color
    var radius: CGFloat
    var depth: CGFloat
    var line: CGFloat
    var shade: Color

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        content.background {
            ZStack {
                if depth > 0 { shape.fill(shade).offset(x: depth, y: depth) }
                shape.fill(fill)
                shape.strokeBorder(PB.C.line, lineWidth: line)
            }
        }
    }
}

extension View {
    /// `radius` 999 makes a capsule. `depth` 0 draws the outline without a shadow.
    func sticker(_ fill: Color = PB.C.surface, radius: CGFloat = 18, depth: CGFloat = 3,
                 line: CGFloat = 2.5, shade: Color = PB.C.line) -> some View {
        modifier(Sticker(fill: fill, radius: radius, depth: depth, line: line, shade: shade))
    }

    /// The number pad has no return key, so once it was up nothing closed it and it
    /// covered the rest of the form. A 완료 button above it and dragging the form both do.
    /// Put it once per screen: two keyboard toolbars in one hierarchy show both buttons.
    func numberPadDismissal() -> some View {
        scrollDismissesKeyboard(.interactively)
            .toolbar {
                ToolbarItemGroup(placement: .keyboard) {
                    Spacer()
                    Button("완료") {
                        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
                    }
                    .bold()
                    .accessibilityHint("숫자 키패드를 닫아요")
                }
            }
    }
}

struct GameButtonStyle: ButtonStyle {
    var color: Color = PB.C.brandYellow
    var text: Color = PB.C.ink
    var shade: Color = PB.C.line
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.isEnabled) private var enabled
    func makeBody(configuration: Configuration) -> some View {
        let pressed = configuration.isPressed
        configuration.label
            .font(PB.F.display(19, relativeTo: .body))
            .foregroundStyle(text)
            // Large text sizes wrap to a second line instead of cutting the label.
            .lineLimit(2).multilineTextAlignment(.center).minimumScaleFactor(0.85)
            .frame(maxWidth: .infinity, minHeight: 24)
            .padding(.horizontal, 14).padding(.vertical, 15)
            // Pressing pushes the sticker into its shadow.
            .sticker(color, radius: 18, depth: pressed ? 1 : 4, shade: shade)
            .offset(x: pressed ? 3 : 0, y: pressed ? 3 : 0)
            .opacity(enabled ? 1 : 0.45)
            .animation(reduceMotion ? nil : .easeOut(duration: 0.1), value: pressed)
    }
}

extension GameButtonStyle {
    /// The dark "finish" button of the work controls.
    static var dark: GameButtonStyle { GameButtonStyle(color: PB.C.ink, text: PB.C.brandYellow, shade: PB.C.darkButtonShade) }
    static var white: GameButtonStyle { GameButtonStyle(color: .white) }
}

struct BigButton: View {
    let title: String
    let color: Color
    let action: () -> Void
    var body: some View { Button(title, action: action).buttonStyle(GameButtonStyle(color: color)) }
}

/// Points as a tilted yellow sticker.
struct PointBadge: View {
    let amount: Int
    var body: some View {
        HStack(spacing: 6) {
            Text("P").font(PB.F.display(12, relativeTo: .caption2))
                .frame(width: 22, height: 22)
                .background(Circle().fill(.white))
                .overlay(Circle().strokeBorder(PB.C.line, lineWidth: 2))
            Text(amount.formatted()).font(PB.F.display(18, relativeTo: .headline))
                .monospacedDigit().lineLimit(1).minimumScaleFactor(0.65)
        }
        .foregroundStyle(PB.C.ink)
        .padding(.leading, 8).padding(.trailing, 14).frame(minHeight: 40)
        .sticker(PB.C.brandYellow, radius: 14)
        .rotationEffect(.degrees(3))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("사용 가능한 포인트 \(amount.points)")
    }
}

struct GameCard: ViewModifier {
    var color: Color = PB.C.surface
    func body(content: Content) -> some View {
        content.padding(18).frame(maxWidth: .infinity, alignment: .leading)
            .sticker(color, radius: 22, depth: 4)
    }
}
extension View {
    func gameCard(_ color: Color = PB.C.surface) -> some View { modifier(GameCard(color: color)) }
}

/// An outlined progress bar.
struct StickerProgress: View {
    var value: Double
    var fill: Color = PB.C.brandYellow
    var height: CGFloat = 10
    /// White on bright stickers; the default follows light and dark mode on plain cards.
    var track: Color = PB.C.track

    var body: some View {
        GeometryReader { proxy in
            ZStack(alignment: .leading) {
                Capsule().fill(track)
                Capsule().fill(fill).frame(width: proxy.size.width * min(1, max(0, value)))
            }
        }
        .frame(height: height)
        .clipShape(Capsule())
        .overlay(Capsule().strokeBorder(PB.C.line, lineWidth: 2))
        .accessibilityElement()
        .accessibilityValue("\(Int((min(1, max(0, value)) * 100).rounded()))퍼센트")
    }
}

/// A small outlined label, as on the home screen's glance row.
struct StickerChip: View {
    let text: String
    var color: Color = PB.C.surface
    var body: some View {
        Text(text).font(.caption.bold()).foregroundStyle(color == PB.C.surface ? PB.C.textBrown : PB.C.ink)
            .lineLimit(1)
            .padding(.horizontal, 10).frame(minHeight: 32)
            .sticker(color, radius: 999, depth: 2, line: 2)
    }
}

/// The bottom edge of the 3D panel: only the rounded bottom gets the outline.
struct PanelEdge: Shape {
    var radius: CGFloat
    func path(in rect: CGRect) -> Path {
        var path = Path()
        let r = min(radius, rect.height)
        path.move(to: CGPoint(x: rect.minX, y: rect.maxY - r))
        path.addArc(center: CGPoint(x: rect.minX + r, y: rect.maxY - r), radius: r,
                    startAngle: .degrees(180), endAngle: .degrees(90), clockwise: true)
        path.addLine(to: CGPoint(x: rect.maxX - r, y: rect.maxY))
        path.addArc(center: CGPoint(x: rect.maxX - r, y: rect.maxY - r), radius: r,
                    startAngle: .degrees(90), endAngle: .degrees(0), clockwise: true)
        return path
    }
}

/// Mint paper with small dots, behind the room.
struct DotPaper: View {
    var body: some View {
        Canvas { context, size in
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(PB.C.mint))
            let dot = GraphicsContext.Shading.color(PB.C.ink.opacity(0.13))
            for x in stride(from: 8.4, to: size.width, by: 20) {
                for y in stride(from: 8.4, to: size.height, by: 20) {
                    context.fill(Path(ellipseIn: CGRect(x: x, y: y, width: 3.2, height: 3.2)), with: dot)
                }
            }
        }
        .accessibilityHidden(true)
    }
}

extension View {
    /// A picture panel (a 3D view on its backdrop): clipped, with the outline drawn
    /// on top so the picture never covers it, and a hard shadow.
    func stickerPanel(radius: CGFloat = 28, depth: CGFloat = 4) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        return clipShape(shape)
            .overlay(shape.strokeBorder(PB.C.line, lineWidth: 2.5))
            .background(shape.fill(PB.C.line).offset(x: depth, y: depth))
    }

    /// A small flat label such as a price or a state: Jua on a fill with a thin outline.
    func stickerTag(_ color: Color) -> some View {
        font(PB.F.display(13, relativeTo: .caption))
            .foregroundStyle(color == PB.C.surface ? PB.C.textBrown : PB.C.ink)
            .padding(.horizontal, 9).padding(.vertical, 4)
            .sticker(color, radius: 10, depth: 0, line: 2)
    }

    /// A Form or List on the cream page instead of the system grey.
    func stickerFormBackground() -> some View {
        scrollContentBackground(.hidden).background(PB.C.bg.ignoresSafeArea())
    }

    /// Rows of a Form or List section on the card colour, so they match the stickers in dark mode too.
    func stickerRows() -> some View { listRowBackground(PB.C.surface) }
}

/// A Form or List section title in Jua.
struct StickerHeader: View {
    let title: LocalizedStringKey
    init(_ title: LocalizedStringKey) { self.title = title }
    var body: some View {
        Text(title).font(PB.F.display(16, relativeTo: .subheadline))
            .foregroundStyle(PB.C.textBrown).textCase(nil)
    }
}

/// The app's own tab bar: an outlined white bar whose current tab is a yellow sticker.
struct StickerTabBar: View {
    @Binding var selection: AppRouter.Tab
    private let tabs: [(AppRouter.Tab, String, String)] = [
        (.home, "삐약이", "house"), (.decorate, "꾸미기", "sparkles"),
        (.history, "기록", "calendar"), (.settings, "설정", "slider.horizontal.3"),
    ]

    var body: some View {
        HStack(spacing: 6) {
            ForEach(tabs, id: \.0) { tab, title, symbol in
                let selected = selection == tab
                Button { selection = tab } label: {
                    VStack(spacing: 2) {
                        Image(systemName: symbol).font(.system(size: 19, weight: .semibold))
                        Text(title).font(PB.F.display(12, relativeTo: .caption2))
                    }
                    .foregroundStyle(selected ? PB.C.ink : PB.C.textBrown)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .background {
                        if selected {
                            RoundedRectangle(cornerRadius: 14, style: .continuous).fill(PB.C.brandYellow)
                                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(PB.C.line, lineWidth: 2))
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(title)
                .accessibilityAddTraits(selected ? [.isSelected, .isButton] : .isButton)
            }
        }
        .padding(6)
        .sticker(PB.C.surface, radius: 22, depth: 4)
        .sensoryFeedback(.selection, trigger: selection)
    }
}

extension DecorSlot {
    var title: String {
        switch self {
        case .bg: "방 테마"
        case .wallDeco: "벽 장식"
        case .bigFurniture: "가구"
        case .floorProp: "소품"
        case .rug: "러그"
        case .bodyFront: "옷"
        case .headTop: "모자"
        case .eyes: "안경"
        case .headband: "머리띠"
        case .neck: "목 장식"
        case .streetProp: "골목 소품"
        case .farmProp: "텃밭 소품"
        case .roofProp: "옥상 소품"
        case .campProp: "캠핑 소품"
        }
    }
    var symbol: String {
        switch self {
        case .bg: "house.fill"
        case .wallDeco: "photo.artframe"
        case .bigFurniture: "sofa.fill"
        case .floorProp: "leaf.fill"
        case .rug: "square.stack.3d.down.right.fill"
        case .bodyFront: "tshirt.fill"
        case .headTop: "crown.fill"
        case .eyes: "eyeglasses"
        case .headband: "sparkles"
        case .neck: "heart.fill"
        case .streetProp: "storefront.fill"
        case .farmProp: "carrot.fill"
        case .roofProp: "building.2.fill"
        case .campProp: "tent.fill"
        }
    }
}
