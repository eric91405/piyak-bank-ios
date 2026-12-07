import SwiftUI
import SwiftData
import UserNotifications
import UniformTypeIdentifiers
import AppIntents

struct SettingsView: View {
    @Query private var transactions: [PointTransaction]
    @Query(sort: \WorkSession.startedAt) private var records: [WorkSession]
    private var total: Int { transactions.filter { $0.kind == .accrual }.reduce(0) { $0 + $1.amount } }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    // The profile as a yellow sticker card on the page, outside the grouped rows.
                    HStack(spacing: 16) {
                        Image("AppMascot").resizable().scaledToFit()
                            .frame(width: 60, height: 60).accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 5) {
                            Text("나와 삐약이").font(PB.F.display(22, relativeTo: .title3))
                            Text("Lv. \(max(1, total / RewardPolicy.pointsPerLevel + 1)) · 완료한 근무 \(records.filter { !$0.isActive }.count)회")
                                .font(.caption.weight(.medium))
                        }
                    }
                    .foregroundStyle(PB.C.ink)
                    .padding(.horizontal, 16).padding(.vertical, 12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .sticker(PB.C.brandYellow, radius: 22, depth: 4)
                    .padding(.trailing, 4).padding(.bottom, 4)
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets())
                }
                Section {
                    NavigationLink { WorkSettingsView() } label: {
                        SettingsMenuLabel("근무 설정", detail: "시급 · 알림 · 잠금화면", symbol: "clock", color: PB.C.brandYellow)
                    }
                    NavigationLink { PaySettingsView() } label: {
                        SettingsMenuLabel("급여 계산", detail: "주휴수당 · 월급날 · 목표", symbol: "wonsign.circle", color: PB.C.peach)
                    }
                    NavigationLink { RewardGuideView() } label: {
                        SettingsMenuLabel("꾸미기 보상", detail: "적립 기준 · 레벨", symbol: "sparkles", color: PB.C.mint)
                    }
                    NavigationLink { DataManagementView() } label: {
                        SettingsMenuLabel("내 데이터", detail: "내보내기 · 초기화", symbol: "tray", color: PB.C.lilac)
                    }
                } header: { StickerHeader("나의 설정") }
                .stickerRows()
                Section {
                    NavigationLink { HelpView() } label: {
                        SettingsMenuLabel("이용 안내", detail: "주요 기능 사용법", symbol: "questionmark.circle", color: PB.C.mint)
                    }
                    NavigationLink { SupportView() } label: {
                        SettingsMenuLabel("문의하기", detail: "지원 연락처 · 앱 정보", symbol: "envelope", color: PB.C.brandYellow)
                    }
                    NavigationLink { PrivacyView() } label: {
                        SettingsMenuLabel("개인정보 처리방침", detail: "정보 보관 · 삭제", symbol: "hand.raised", color: PB.C.lilac)
                    }
                } header: { StickerHeader("도움말 및 정보") }
                .stickerRows()
            }
            .navigationTitle("설정").navigationBarTitleDisplayMode(.inline)
            .stickerFormBackground()
        }
    }
}

private struct SettingsMenuLabel: View {
    let title: String
    let detail: String
    let symbol: String
    let color: Color

    init(_ title: String, detail: String, symbol: String, color: Color) {
        self.title = title
        self.detail = detail
        self.symbol = symbol
        self.color = color
    }

    var body: some View {
        HStack(spacing: 14) {
            // A small outlined sticker icon on a bright fill.
            Image(systemName: symbol).font(.body.weight(.semibold))
                .foregroundStyle(PB.C.ink)
                .frame(width: 34, height: 34)
                .sticker(color, radius: 10, depth: 0, line: 2)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(PB.F.display(17, relativeTo: .body)).foregroundStyle(PB.C.textBrown)
                Text(detail).font(.caption).foregroundStyle(.secondary)
            }
        }.padding(.vertical, 4)
    }
}

private struct WorkSettingsView: View {
    @EnvironmentObject private var session: SessionController
    @Environment(\.scenePhase) private var phase
    @State private var showWage = false
    @State private var notificationStatus = "확인 중"
    @State private var liveActivityEnabled = WorkActivityManager.shared.isEnabled
    @State private var liveActivitySystemAllowed = true

    var body: some View {
        Form {
            Section {
                Button { showWage = true } label: {
                    LabeledContent("기본 시급", value: session.preferredWage.won)
                }.disabled(session.current != nil)
                Text("진행 중인 근무의 시급은 바뀌지 않아요. 종료 후 기록에서 수정할 수 있어요.")
                    .font(.caption).foregroundStyle(.secondary)
            } header: { StickerHeader("근무") }
            .stickerRows()
            Section {
                Toggle("근무 중 알림", isOn: Binding(get: { session.notificationsEnabled }, set: { enabled in
                    Task {
                        if enabled {
                            let granted = await NotificationScheduler().requestAuth()
                            session.notificationsEnabled = granted
                        } else { session.notificationsEnabled = false }
                        await refreshPermission()
                    }
                }))
                Picker("알림 간격", selection: $session.interval) {
                    ForEach(ReminderInterval.allCases, id: \.self) { Text("\($0.rawValue)분").tag($0) }
                }.disabled(!session.notificationsEnabled)
                LabeledContent("시스템 권한", value: notificationStatus)
                Link("시스템 알림 설정 열기", destination: URL(string: UIApplication.openSettingsURLString)!)
            } header: { StickerHeader("알림") } footer: {
                Text("근무 중 최대 24시간 앞까지 예약해요. 집중 모드와 시스템 설정에 따라 늦게 도착할 수 있어요.")
            }.stickerRows()
            Section {
                Toggle("잠금화면에 근무 표시", isOn: Binding(get: { liveActivityEnabled }, set: { value in
                    liveActivityEnabled = value
                    WorkActivityManager.shared.isEnabled = value
                    WorkActivityManager.shared.sync(session.snapshot)
                }))
                if !liveActivitySystemAllowed {
                    Text("시스템 설정에서 삐약뱅크의 ‘실시간 현황’이 꺼져 있어요.").font(.caption).foregroundStyle(.secondary)
                }
            } header: { StickerHeader("잠금화면 · 다이나믹 아일랜드") } footer: {
                Text("근무 중에는 휴식을 뺀 근무 시간과 시급, 잠깐 쉬기·근무 마치기 버튼을 보여 줘요. 근무 마치기는 잠금을 해제해야 실행돼요.")
            }.stickerRows()
            Section {
                ShortcutsLink()
            } header: { StickerHeader("Siri와 단축어") } footer: {
                Text("‘삐약뱅크 출근’, ‘삐약뱅크 잠깐 쉬기’, ‘삐약뱅크 퇴근’처럼 말하거나 단축어·제어 센터에 넣어 앱을 열지 않고 기록해요. 시작할 때는 기본 시급을 써요.")
            }.stickerRows()
        }
        .navigationTitle("근무 설정").navigationBarTitleDisplayMode(.inline)
        .stickerFormBackground()
        .task { await refreshPermission() }
        .onChange(of: phase) { _, value in
            if value == .active { Task { await refreshPermission() } }
        }
        .onAppear { liveActivitySystemAllowed = WorkActivityManager.shared.systemAllowsActivities }
        .sheet(isPresented: $showWage) {
            NavigationStack {
                WagePreferenceView(wage: session.preferredWage) { value in
                    session.preferredWage = value; showWage = false
                }
            }.presentationDetents([.medium, .large])
        }
    }
    private func refreshPermission() async {
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        switch settings.authorizationStatus {
        case .authorized, .provisional: notificationStatus = "허용됨"
        case .denied: notificationStatus = "꺼져 있음"
        default: notificationStatus = "아직 요청하지 않음"
        }
    }
}

private struct RewardGuideView: View {
    @Query private var transactions: [PointTransaction]

    var body: some View {
        Form {
            Section {
                LabeledContent("타이머 근무", value: "10분에 100P")
                LabeledContent("하루 적립 한도", value: RewardPolicy.pointsPerDay.points)
                LabeledContent("하루 기준", value: "한국 시간 00시")
                Text("시급과 무관하며 휴식은 제외해요. 기록을 직접 추가·수정해도 보상이 늘지 않고, 이미 받은 포인트와 레벨은 기록을 수정·삭제해도 유지돼요.")
                    .font(.caption).foregroundStyle(.secondary)
                Text("한 타이머의 보상은 누적 유급 근무 24시간까지만 계산해요. 그 뒤에도 예상 수익은 계속 기록되며, 보상을 다시 모으려면 근무를 마치고 새로 시작해 주세요. 새로 시작해도 하루 적립 한도는 유지돼요.")
                    .font(.caption).foregroundStyle(.secondary)
                if transactions.contains(where: { $0.kind == .migration }) {
                    Text("이전 포인트는 새 아이템 가격에 맞춰 20분의 1로 전환했어요. 전환 포인트는 최대 4,800P이며 레벨에는 반영되지 않아요. 근무 기록과 보유 아이템은 유지돼요.")
                        .font(.caption).foregroundStyle(.secondary)
                }
            } header: { StickerHeader("꾸미기 보상") }
            .stickerRows()
            Section {
                Text("누적 타이머 보상 4,800P마다 한 레벨씩 자라요. 포인트를 사용해도 레벨은 줄지 않아요.")
                Text("포인트는 방 꾸미기용이며 현금 가치나 송금·인출 기능이 없어요.")
                    .font(.footnote).foregroundStyle(.secondary)
            } header: { StickerHeader("삐약이의 성장") }
            .stickerRows()
        }
        .navigationTitle("꾸미기 보상").navigationBarTitleDisplayMode(.inline)
        .stickerFormBackground()
    }
}

private struct DataManagementView: View {
    @EnvironmentObject private var session: SessionController
    @Query private var transactions: [PointTransaction]
    @Query(sort: \WorkSession.startedAt) private var records: [WorkSession]
    @State private var confirmReset = false
    @State private var showExport = false
    @State private var document = CSVDocument(text: "")
    @State private var exportName = "PiyakBank-records"

    var body: some View {
        Form {
            Section {
                Button("근무 기록 CSV 내보내기", systemImage: "square.and.arrow.up") {
                    session.perform {
                        exportName = "PiyakBank-work-records"
                        document = CSVDocument(text: try DataExport.records(records))
                        showExport = true
                    }
                }
                Button("포인트 원장 CSV 내보내기", systemImage: "list.bullet.rectangle") {
                    exportName = "PiyakBank-point-ledger"
                    document = CSVDocument(text: DataExport.ledger(transactions))
                    showExport = true
                }
            } header: { StickerHeader("내보내기") }
            .stickerRows()
            Section {
                Button("모든 기록 초기화", systemImage: "trash", role: .destructive) { confirmReset = true }
            } header: { StickerHeader("초기화") } footer: {
                Text("근무 기록, 포인트와 보유 아이템을 모두 삭제해요. CSV는 열람·보관용이며 앱으로 다시 가져올 수 없어요.")
            }.stickerRows()
        }
        .navigationTitle("내 데이터").navigationBarTitleDisplayMode(.inline)
        .stickerFormBackground()
        .confirmationDialog("모든 근무와 포인트를 지울까요?", isPresented: $confirmReset, titleVisibility: .visible) {
            Button("모든 데이터 삭제", role: .destructive) { session.perform { try session.resetAll() } }
        } message: {
            Text("진행 중인 근무, 기록, 포인트, 구매한 아이템을 삭제하고 기본 방으로 돌아가요. 되돌릴 수 없으니 먼저 CSV로 내보내 주세요.")
        }
        .fileExporter(isPresented: $showExport, document: document, contentType: .commaSeparatedText, defaultFilename: exportName) { result in
            if case .failure(let error) = result { session.errorMessage = "내보내지 못했어요. \(error.localizedDescription)" }
        }
    }
}

private struct WagePreferenceView: View {
    @Environment(\.dismiss) private var dismiss
    @State var text: String
    let save: (Int) -> Void
    init(wage: Int, save: @escaping (Int) -> Void) { _text = State(initialValue: String(wage)); self.save = save }
    var body: some View {
        Form {
            Group {
                TextField("시급 (원)", text: $text).keyboardType(.numberPad)
                Text("1~1,000,000원 · 다음 근무의 예상 수익에 적용돼요. 꾸미기 포인트에는 영향을 주지 않아요.").font(.footnote).foregroundStyle(.secondary)
                Button("저장") { if let wage = Int(text) { save(wage) } }
                    .disabled(!(1...EarningsCalculator.maximumWage).contains(Int(text) ?? 0))
            }.stickerRows()
        }.stickerFormBackground()
            .numberPadDismissal()
            .navigationTitle("기본 시급").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("취소") { dismiss() } } }
    }
}

struct CSVDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.commaSeparatedText] }
    var text: String
    init(text: String) { self.text = text }
    init(configuration: ReadConfiguration) throws { text = String(data: configuration.file.regularFileContents ?? Data(), encoding: .utf8) ?? "" }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: Data(text.utf8)) }
}

@MainActor
enum DataExport {
    private static func row(_ fields: [String]) -> String {
        fields.map { "\"" + $0.replacingOccurrences(of: "\"", with: "\"\"") + "\"" }.joined(separator: ",")
    }
    static func records(_ records: [WorkSession]) throws -> String {
        let formatter = ISO8601DateFormatter()
        let now = Date()
        var rows = [row(["근무ID", "상태", "구간시작UTC", "구간종료UTC", "시급원", "유급초", "근무전체예상수익원_첫구간에만"])]
        for record in records {
            for (index, segment) in try record.decodedSegments().enumerated() {
                rows.append(row([record.id, record.isActive ? "진행중" : "완료", formatter.string(from: segment.start),
                    formatter.string(from: segment.end ?? now), String(segment.hourlyWage),
                    String(Int(EarningsCalculator.workingSeconds([segment], until: now))), index == 0 ? String(record.accrued(until: now)) : ""]))
            }
        }
        return "\u{FEFF}" + rows.joined(separator: "\r\n") + "\r\n"
    }
    static func ledger(_ transactions: [PointTransaction]) -> String {
        let formatter = ISO8601DateFormatter()
        var rows = [row(["거래ID", "종류", "기준일시UTC", "포인트", "관련ID", "메모"])]
        rows += transactions.sorted { $0.date < $1.date }.map {
            row([$0.id.uuidString, $0.kindRaw, formatter.string(from: $0.date), String($0.amount), $0.relatedId ?? "", $0.note ?? ""])
        }
        return "\u{FEFF}" + rows.joined(separator: "\r\n") + "\r\n"
    }
}
