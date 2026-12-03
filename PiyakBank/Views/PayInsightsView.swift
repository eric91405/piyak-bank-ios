import SwiftUI
import SwiftData

/// 이번 주 근무·예상 주휴수당과 월급날 카드. 모두 세전 참고치이고 기기 현지 달력을 따른다.
struct PayInsights {
    let settings: PaySettings
    let week: PayEstimates.WeekSummary
    let payday: Date?
    let previous: PayEstimates.PeriodSummary
    let current: PayEstimates.PeriodSummary

    init(records: [WorkSession], settings: PaySettings, now: Date, calendar: Calendar = .current) {
        self.settings = settings
        let segments = records.map(\.segments)
        week = PayEstimates.week(containing: now, records: segments, firstWeekday: settings.firstWeekday,
                                 now: now, calendar: calendar)
        payday = settings.payday > 0 ? PayEstimates.nextPayday(onOrAfter: now, payday: settings.payday, calendar: calendar) : nil
        let currentInterval = PayEstimates.periodInterval(containing: now, startDay: settings.periodStart, calendar: calendar)
        let previousStart = calendar.date(byAdding: .month, value: -1, to: currentInterval.start) ?? currentInterval.start
        current = PayEstimates.period(currentInterval, records: segments, now: now, calendar: calendar)
        previous = PayEstimates.period(DateInterval(start: previousStart, end: currentInterval.start),
                                       records: segments, now: now, calendar: calendar)
    }

    func daysUntilPayday(from now: Date, calendar: Calendar = .current) -> Int? {
        payday.map { PayEstimates.daysUntil($0, from: now, calendar: calendar) }
    }
}

enum PayText {
    static func hours(_ seconds: TimeInterval) -> String {
        let total = max(0, Int(seconds))
        if total > 0 && total < 60 { return "1분 미만" }
        let h = total / 3600, m = total % 3600 / 60
        if h == 0 { return "\(m)분" }
        return m == 0 ? "\(h)시간" : "\(h)시간 \(m)분"
    }

    static func range(_ interval: DateInterval, calendar: Calendar = .current) -> String {
        let last = calendar.date(byAdding: .day, value: -1, to: interval.end) ?? interval.end
        let style = Date.FormatStyle.dateTime.month(.defaultDigits).day().locale(Locale(identifier: "ko_KR"))
        return "\(interval.start.formatted(style)) ~ \(last.formatted(style))"
    }

    static func dDay(_ days: Int) -> String { days == 0 ? "오늘이 월급날" : "D-\(days)" }

    static let allowanceNote = "세전 참고치예요. 한 주 15시간 이상 일하고 정해진 근무일을 모두 나갔을 때 받을 수 있어요. 실제 지급은 근로계약과 사업장에 따라 달라요."
}

/// 기록 탭 맨 위에 보이는 이번 주·월급날 카드
struct PayInsightCards: View {
    let insights: PayInsights
    let now: Date
    @State private var showSettings = false
    /// 글씨(ink)가 늘 어두워서 다크 모드에서도 밝은 바탕을 쓴다. 홈의 민트 카드와 같은 방식.
    private static let promptYellow = Color(hex: 0xFFE6A1)

    var body: some View {
        VStack(spacing: 16) {
            weekCard
            paydayCard
        }
        .sheet(isPresented: $showSettings) {
            NavigationStack {
                PaySettingsView()
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button("완료") { showSettings = false } } }
            }
        }
    }

    private var weekCard: some View {
        let week = insights.week
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Label("이번 주", systemImage: "calendar.badge.clock").font(.subheadline.bold())
                Spacer()
                Text(PayText.range(week.interval)).font(.caption).foregroundStyle(PB.C.secondary)
            }
            Text("근무 \(PayText.hours(week.paidSeconds)) · 예상 \(week.earnings.won)")
                .font(.headline).monospacedDigit()
            if insights.settings.allowanceEnabled {
                if week.qualifies {
                    HStack(alignment: .firstTextBaseline) {
                        Text("예상 주휴수당").font(.subheadline)
                        Spacer()
                        Text(week.allowance.won).font(.system(.title2, design: .rounded, weight: .heavy)).monospacedDigit()
                    }
                } else {
                    ProgressView(value: min(week.paidSeconds, PayEstimates.weeklyAllowanceThreshold),
                                 total: PayEstimates.weeklyAllowanceThreshold).tint(PB.C.accent)
                    Text("주휴수당 조건(주 15시간)까지 \(PayText.hours(week.remainingToThreshold)) 남았어요")
                        .font(.caption).foregroundStyle(PB.C.secondary)
                }
                Text(PayText.allowanceNote).font(.caption2).foregroundStyle(PB.C.secondary)
            }
        }
        .foregroundStyle(PB.C.textBrown)
        .frame(maxWidth: .infinity, alignment: .leading)
        .gameCard()
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var paydayCard: some View {
        if let payday = insights.payday, let days = insights.daysUntilPayday(from: now) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Label("월급날", systemImage: "wonsign.circle.fill").font(.subheadline.bold())
                    Spacer()
                    Button("설정") { showSettings = true }.font(.caption.bold())
                }
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(PayText.dDay(days)).font(.system(.title, design: .rounded, weight: .heavy))
                    Text(payday, format: .dateTime.month().day().weekday().locale(Locale(identifier: "ko_KR")))
                        .font(.subheadline).foregroundStyle(PB.C.secondary)
                }
                periodRow("지난 정산 기간", insights.previous, note: nil)
                periodRow("이번 정산 기간", insights.current, note: "쌓이는 중")
                if insights.settings.goal > 0 {
                    let goal = insights.settings.goal
                    ProgressView(value: Double(min(insights.current.earnings, goal)), total: Double(goal)).tint(PB.C.accent)
                    let percent = min(999, insights.current.earnings * 100 / goal)
                    Text(insights.current.earnings >= goal
                         ? "이번 기간 목표 \(goal.won) 달성 · \(percent)%"
                         : "이번 기간 목표 \(goal.won) · \(percent)%")
                        .font(.caption).foregroundStyle(PB.C.secondary)
                }
                Text("세전 예상 수익이에요. 어느 기간이 이번 월급에 들어가는지는 근로계약을 확인해 주세요.")
                    .font(.caption2).foregroundStyle(PB.C.secondary)
            }
            .foregroundStyle(PB.C.textBrown)
            .frame(maxWidth: .infinity, alignment: .leading)
            .gameCard()
        } else {
            Button { showSettings = true } label: {
                HStack(spacing: 14) {
                    Image(systemName: "wonsign.circle.fill").font(.title2).foregroundStyle(PB.C.ink)
                        .frame(width: 48, height: 48).background(.white.opacity(0.6), in: RoundedRectangle(cornerRadius: 16))
                    VStack(alignment: .leading, spacing: 4) {
                        Text("월급날을 정해 보세요").font(.headline)
                        Text("D-day와 정산 기간별 예상 수익을 보여 드려요").font(.caption)
                    }
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right").font(.subheadline.bold())
                }.foregroundStyle(PB.C.ink).gameCard(Self.promptYellow)
            }.buttonStyle(.plain)
        }
    }

    private func periodRow(_ title: String, _ period: PayEstimates.PeriodSummary, note: String?) -> some View {
        ViewThatFits(in: .horizontal) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.caption.bold())
                    Text(PayText.range(period.interval)).font(.caption2).foregroundStyle(PB.C.secondary)
                }
                Spacer()
                Text(period.earnings.won + (note.map { " · \($0)" } ?? "")).font(.subheadline.bold()).monospacedDigit()
            }
            VStack(alignment: .leading, spacing: 2) {
                Text("\(title) · \(PayText.range(period.interval))").font(.caption.bold())
                Text(period.earnings.won + (note.map { " · \($0)" } ?? "")).font(.subheadline.bold()).monospacedDigit()
            }
        }
    }
}

/// 홈의 작은 요약. 누르면 기록 탭으로 간다.
struct PayGlanceRow: View {
    let insights: PayInsights
    let now: Date

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Image(systemName: "calendar.badge.clock").foregroundStyle(PB.C.accent)
                Text("이번 주 \(PayText.hours(insights.week.paidSeconds))").bold()
                Spacer(minLength: 4)
                if let days = insights.daysUntilPayday(from: now) {
                    Text("월급날 \(PayText.dDay(days))").font(.caption.bold())
                        .padding(.horizontal, 8).padding(.vertical, 4)
                        .background(PB.C.brandYellow, in: Capsule()).foregroundStyle(PB.C.ink)
                }
                Image(systemName: "chevron.right").font(.caption.bold()).foregroundStyle(PB.C.secondary)
            }
            if insights.settings.allowanceEnabled {
                Text(insights.week.qualifies
                     ? "예상 주휴수당 \(insights.week.allowance.won) · 세전 참고치"
                     : "주휴수당 조건까지 \(PayText.hours(insights.week.remainingToThreshold))")
                    .font(.caption).foregroundStyle(PB.C.secondary)
            }
        }
        .font(.subheadline)
        .foregroundStyle(PB.C.textBrown)
        .frame(maxWidth: .infinity, alignment: .leading)
        .gameCard()
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
        .accessibilityHint("기록 탭에서 자세히 봐요")
    }
}

struct PaySettingsView: View {
    @AppStorage(PaySettings.kAllowanceEnabled, store: AppConfig.shared) private var allowanceEnabled = true
    @AppStorage(PaySettings.kFirstWeekday, store: AppConfig.shared) private var firstWeekday = PayEstimates.defaultFirstWeekday
    @AppStorage(PaySettings.kPayday, store: AppConfig.shared) private var payday = 0
    @AppStorage(PaySettings.kPeriodStart, store: AppConfig.shared) private var periodStart = 1
    @AppStorage(PaySettings.kGoal, store: AppConfig.shared) private var goal = 0
    @State private var goalText = ""

    private let weekdays = ["일요일", "월요일", "화요일", "수요일", "목요일", "금요일", "토요일"]

    var body: some View {
        Form {
            Section {
                Toggle("주휴수당 예상 보기", isOn: $allowanceEnabled)
                Picker("한 주의 시작", selection: $firstWeekday) {
                    ForEach(1...7, id: \.self) { Text(weekdays[$0 - 1]).tag($0) }
                }
            } header: { Text("주휴수당") } footer: {
                Text("한 주 근무가 15시간 이상이면 (주 근무시간 ÷ 40, 최대 1) × 8시간 × 그 주 평균 시급으로 계산해요. 휴식은 빼요. \(PayText.allowanceNote)")
            }
            Section {
                Picker("월급날", selection: $payday) {
                    Text("정하지 않음").tag(0)
                    ForEach(1...30, id: \.self) { Text("매달 \($0)일").tag($0) }
                    Text("매달 말일").tag(31)
                }
                Picker("정산 시작일", selection: $periodStart) {
                    ForEach(1...28, id: \.self) { Text("매달 \($0)일").tag($0) }
                }
            } header: { Text("월급날") } footer: {
                Text("예: 1일부터 말일까지 일한 돈을 다음 달 10일에 받으면 정산 시작일은 1일, 월급날은 10일이에요. 없는 날짜는 그달 말일로 계산해요.")
            }
            Section {
                HStack {
                    TextField("목표 없음", text: $goalText).keyboardType(.numberPad)
                        .accessibilityLabel("정산 기간 목표 수익, 원")
                        .onChange(of: goalText) { _, value in
                            let digits = value.filter(\.isNumber)
                            if digits != value { goalText = digits; return }
                            goal = min(PaySettings.maximumGoal, Int(digits) ?? 0)
                        }
                    Text("원").foregroundStyle(.secondary)
                }
            } header: { Text("목표 수익") } footer: {
                Text("정산 기간마다 모으고 싶은 금액이에요. 기록 탭에서 진행률을 보여 드려요. 비우면 목표를 꺼요.")
            }
        }
        .navigationTitle("급여 계산").navigationBarTitleDisplayMode(.inline)
        .scrollContentBackground(.hidden).background(PB.C.bg)
        .onAppear { goalText = goal > 0 ? String(goal) : "" }
    }
}

/// 급여 계산 설정이 바뀌면 바로 다시 그리도록 저장값을 구독한다.
struct PaySettingsReader<Content: View>: View {
    @AppStorage(PaySettings.kAllowanceEnabled, store: AppConfig.shared) private var allowanceEnabled = true
    @AppStorage(PaySettings.kFirstWeekday, store: AppConfig.shared) private var firstWeekday = PayEstimates.defaultFirstWeekday
    @AppStorage(PaySettings.kPayday, store: AppConfig.shared) private var payday = 0
    @AppStorage(PaySettings.kPeriodStart, store: AppConfig.shared) private var periodStart = 1
    @AppStorage(PaySettings.kGoal, store: AppConfig.shared) private var goal = 0
    @ViewBuilder let content: (PaySettings) -> Content

    var body: some View {
        // 범위 검사는 PaySettings(defaults:)와 같은 규칙을 쓴다.
        let _ = (allowanceEnabled, firstWeekday, payday, periodStart, goal)
        content(PaySettings(defaults: AppConfig.shared ?? .standard))
    }
}
