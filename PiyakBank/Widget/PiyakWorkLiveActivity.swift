import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit

/// 위젯 확장은 앱의 디자인 토큰(PB.C)을 포함하지 않아서 같은 값을 따로 둔다.
enum WidgetPalette {
    static let yellow = Color(red: 1.0, green: 0.859, blue: 0.388)        // 0xFFDB63
    static let cream = Color(red: 0.996, green: 0.957, blue: 0.851)
    static let ink = Color(red: 0.204, green: 0.208, blue: 0.298)         // 0x34354C
    static let lilac = Color(red: 0.894, green: 0.863, blue: 0.969)       // 0xE4DCF7
    static let accent = Color(red: 0.4, green: 0.325, blue: 0.745)        // 0x6653BE
    static let accentOnDark = Color(red: 0.725, green: 0.659, blue: 1.0)  // 0xB9A8FF
}

struct PiyakWorkLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: PiyakWorkAttributes.self) { context in
            WorkLockScreenView(attributes: context.attributes, state: context.state)
                .activityBackgroundTint(WidgetPalette.cream)
                .activitySystemActionForegroundColor(WidgetPalette.ink)
                .widgetURL(URL(string: "piyakbank://home"))
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Image("WidgetMascot").resizable().scaledToFit().frame(width: 40, height: 40)
                        .padding(.leading, 4)
                        .accessibilityHidden(true)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    PaidTimer(state: context.state)
                        .font(.system(.title3, design: .rounded, weight: .bold))
                        .foregroundStyle(context.state.isPaused ? Color.secondary : WidgetPalette.yellow)
                        .lineLimit(1).minimumScaleFactor(0.7)
                        .frame(maxWidth: 110, alignment: .trailing)
                        .padding(.trailing, 4)
                }
                DynamicIslandExpandedRegion(.center) {
                    Text(statusTitle(context.state)).font(.subheadline.bold())
                        .lineLimit(1).minimumScaleFactor(0.8)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    if context.state.finished {
                        Text(finishedLine(context.state)).font(.caption).foregroundStyle(.secondary)
                    } else {
                        HStack(spacing: 8) {
                            Text(detailLine(context.state)).font(.caption2).foregroundStyle(.secondary)
                                .lineLimit(2).frame(maxWidth: .infinity, alignment: .leading)
                            WorkActionButtons(attributes: context.attributes, state: context.state, compact: true)
                        }.padding(.horizontal, 4)
                    }
                }
            } compactLeading: {
                Image("WidgetMascot").resizable().scaledToFit().frame(width: 22, height: 22)
                    .accessibilityLabel(statusTitle(context.state))
            } compactTrailing: {
                PaidTimer(state: context.state)
                    .font(.caption.monospacedDigit().bold())
                    .foregroundStyle(context.state.isPaused ? Color.secondary : WidgetPalette.yellow)
                    .frame(maxWidth: 58)
            } minimal: {
                Image(systemName: context.state.finished ? "checkmark" : (context.state.isPaused ? "pause.fill" : "sun.max.fill"))
                    .foregroundStyle(WidgetPalette.yellow)
                    .accessibilityLabel(statusTitle(context.state))
            }
            .widgetURL(URL(string: "piyakbank://home"))
            .keylineTint(WidgetPalette.yellow)
        }
    }
}

private struct WorkLockScreenView: View {
    let attributes: PiyakWorkAttributes
    let state: PiyakWorkAttributes.ContentState

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            Image("WidgetMascot").resizable().scaledToFit().frame(width: 52, height: 52)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 3) {
                Text(statusTitle(state)).font(.subheadline.bold())
                if state.finished {
                    Text(finishedLine(state)).font(.caption).foregroundStyle(WidgetPalette.ink.opacity(0.7))
                } else {
                    PaidTimer(state: state)
                        .font(.system(.title, design: .rounded, weight: .heavy))
                    Text(detailLine(state)).font(.caption2).foregroundStyle(WidgetPalette.ink.opacity(0.7))
                        .lineLimit(2)
                }
            }
            .foregroundStyle(WidgetPalette.ink)
            .frame(maxWidth: .infinity, alignment: .leading)
            if !state.finished {
                WorkActionButtons(attributes: attributes, state: state, compact: false)
            }
        }
        .padding(16)
    }
}

/// 휴식을 뺀 근무 시간. 쉬는 중이면 멈춰 있고, 일하는 중이면 시스템이 초마다 그린다.
private struct PaidTimer: View {
    let state: PiyakWorkAttributes.ContentState

    var body: some View {
        if state.finished {
            Text(durationText(state.paidSeconds)).monospacedDigit()
        } else {
            Text(timerInterval: state.timerStart...Date.distantFuture,
                 pauseTime: state.isPaused ? state.capturedAt : nil,
                 countsDown: false, showsHours: true)
                .monospacedDigit()
                .accessibilityLabel("휴식 제외 근무 시간")
        }
    }
}

private struct WorkActionButtons: View {
    let attributes: PiyakWorkAttributes
    let state: PiyakWorkAttributes.ContentState
    let compact: Bool

    var body: some View {
        HStack(spacing: 8) {
            if state.isPaused {
                Button(intent: ResumeWorkIntent()) {
                    label("다시", symbol: "play.fill")
                }.tint(WidgetPalette.accent)
                    .accessibilityLabel("다시 일하기")
            } else {
                Button(intent: PauseWorkIntent()) {
                    label("쉬기", symbol: "pause.fill")
                }.tint(WidgetPalette.accent)
                    .accessibilityLabel("잠깐 쉬기")
            }
            Button(intent: StopShownWorkIntent(sessionID: attributes.sessionId)) {
                label("마치기", symbol: "checkmark")
            }.tint(WidgetPalette.ink)
                .accessibilityLabel("근무 마치기")
        }
        .buttonStyle(.borderedProminent)
        .buttonBorderShape(.capsule)
        .font(.caption.bold())
    }

    @ViewBuilder private func label(_ text: String, symbol: String) -> some View {
        if compact {
            Image(systemName: symbol)
        } else {
            VStack(spacing: 2) {
                Image(systemName: symbol)
                Text(text).font(.caption2.bold())
            }.frame(minWidth: 34)
        }
    }
}

private func statusTitle(_ state: PiyakWorkAttributes.ContentState) -> String {
    if state.finished { return "근무를 저장했어요" }
    return state.isPaused ? "쉬는 중" : "삐약이와 근무 중"
}

private func detailLine(_ state: PiyakWorkAttributes.ContentState) -> String {
    if state.isPaused { return "이번 근무 \(state.earned.won) · 휴식은 무급이에요" }
    return "시급 \(state.wage.won) · 휴식 제외 근무 시간"
}

private func finishedLine(_ state: PiyakWorkAttributes.ContentState) -> String {
    "\(durationText(state.paidSeconds)) · 이번 근무 \(state.earned.won) (세전 예상)"
}

private func durationText(_ seconds: TimeInterval) -> String {
    let total = max(0, Int(seconds))
    if total < 60 { return "1분 미만" }
    let hours = total / 3600, minutes = total % 3600 / 60
    return hours == 0 ? "\(minutes)분" : "\(hours)시간 \(minutes)분"
}

/// iOS 18의 제어 센터·잠금화면 버튼. 켜면 근무 시작, 끄면 근무 마치기(잠금 해제 필요).
@available(iOS 18.0, *)
struct PiyakWorkControl: ControlWidget {
    static let kind = "PiyakWorkControl"

    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: Self.kind, provider: WorkControlValueProvider()) { working in
            ControlWidgetToggle("삐약이와 근무", isOn: working, action: SetWorkingIntent()) { isOn in
                Label(isOn ? "근무 중" : "쉬는 날", systemImage: isOn ? "sun.max.fill" : "moon.zzz.fill")
            }
            .tint(.yellow)
        }
        .displayName("삐약뱅크 근무")
        .description("켜면 기본 시급으로 근무를 시작하고, 끄면 근무를 마쳐요.")
    }
}

@available(iOS 18.0, *)
struct WorkControlValueProvider: ControlValueProvider {
    var previewValue: Bool { false }

    func currentValue() async throws -> Bool {
        guard let data = AppConfig.shared?.data(forKey: AppConfig.kSnapshot),
              let snapshot = try? JSONDecoder().decode(SessionSnapshot.self, from: data) else { return false }
        return snapshot.isRunning
    }
}
