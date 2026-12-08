import SwiftUI

struct PrivacyView: View {
    var body: some View {
        List {
            Section {
                Text("시행일: 2026년 9월 17일 · 최근 개정: 2026년 12월 8일 · 운영자: 김민서").font(.caption)
                Link("웹에서 처리방침 보기", destination: AppConfig.privacyPolicyURL)
                Text("삐약뱅크는 회원가입 없이 사용하는 근무 기록·가상 포인트 꾸미기 앱입니다. 앱에 광고, 추적 SDK, 분석 SDK, 개발자 서버가 없으며, 개발자는 앱 안의 근무 기록을 수집하지 않습니다.")
            } header: { StickerHeader("개인정보 처리방침") }
            .stickerRows()
            Section {
                Text("입력한 시급, 근무 시작·종료·휴식 시각, 예상 수익, 포인트 거래 내역과 보상 기준 시간·날짜, 보유 아이템과 설정(월급날·목표 수익 포함)을 기기에 저장합니다. iPhone과 위젯은 App Group 저장소를 사용하며, 근무 중 잠금화면 표시(라이브 액티비티)는 기기 안에서만 갱신합니다. 연결된 Apple Watch에는 근무 상태, 시급과 꾸미기 상태를 전달하며 마지막 상태를 워치에 보관합니다. 홈의 ‘말 걸기’에 입력한 말은 기기 안의 Apple Intelligence 모델로 삐약이의 행동을 고르는 데만 사용하며, 저장하거나 개발자에게 전송하지 않습니다.")
            } header: { StickerHeader("기기에 저장하는 정보") }
            .stickerRows()
            Section {
                Text("알림은 사용자가 켰을 때만 권한을 요청합니다. 옥상 정원에서 찍은 삐약이 사진은 사용자가 저장을 누를 때만 사진 앱에 추가하며, 이때 요청하는 권한은 사진 추가 전용이라 앱이 사진 보관함을 읽지 않습니다. 사진 공유는 사용자가 고른 앱으로 전달됩니다. CSV 내보내기는 사용자가 선택한 저장 위치나 앱으로 전달되며, 그 이후 데이터 관리는 해당 서비스의 정책을 따릅니다. 앱 데이터는 사용자의 Apple 기기 백업 설정에 따라 백업에 포함될 수 있습니다. 기기간 클라우드 동기화와 CSV 가져오기 기능은 제공하지 않습니다.")
            } header: { StickerHeader("선택 기능과 공유") }
            .stickerRows()
            Section {
                Text("개별 근무 기록을 삭제해도 이미 지급한 포인트와 중복 적립 방지를 위한 보상 시간 내역은 유지합니다. 전체 초기화 시에는 이 보상 내역도 함께 삭제합니다.")
                Text("설정 → 내 데이터 → ‘모든 기록 초기화’로 근무 기록, 포인트와 아이템을 삭제할 수 있습니다. 연결된 워치에는 초기화된 상태를 다음 동기화 때 전달합니다. 즉시 워치의 로컬 캐시까지 지우려면 워치 앱도 삭제해 주세요. iPhone 앱을 삭제하면 앱의 로컬 데이터가 제거되지만, 사용자가 내보낸 파일이나 기존 기기 백업은 별도로 삭제해야 합니다.")
            } header: { StickerHeader("보관과 삭제") }
            .stickerRows()
            Section {
                Text("이메일로 문의하면 이메일 주소와 사용자가 보낸 내용을 문의 처리 목적으로 확인합니다. 시급이나 근무 기록 등 민감하게 여기는 내용을 첨부하지 않아도 됩니다. 문의는 처리 완료 후 1년 이내 삭제하며 법령상 보관이 필요한 경우 해당 기간을 따릅니다. 정보 열람·삭제 문의도 아래 주소로 요청할 수 있습니다.")
                Link(AppConfig.supportEmail, destination: URL(string: "mailto:\(AppConfig.supportEmail)")!)
            } header: { StickerHeader("지원 문의") }
            .stickerRows()
            Section {
                Text("수집 항목이나 기능이 바뀌면 이 방침과 앱의 개인정보 표시를 업데이트합니다. 이후 유료 기능을 추가하는 경우 결제와 관련된 안내를 별도로 제공합니다.")
            } header: { StickerHeader("변경 안내") }
            .stickerRows()
        }.stickerFormBackground()
            .navigationTitle("개인정보 처리방침").navigationBarTitleDisplayMode(.inline)
    }
}

struct HelpView: View {
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var showingGuide = false

    var body: some View {
        List {
            Section {
                // The guide as a mint sticker card on the page, like the home shop link.
                Button { showingGuide = true } label: {
                    HStack(spacing: 14) {
                        Image(systemName: "play.rectangle.fill").font(.title2).foregroundStyle(PB.C.ink)
                            .frame(width: 48, height: 48).sticker(.white, radius: 16, depth: 0, line: 2)
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 5) {
                            Text("처음 사용 가이드 다시 보기").font(PB.F.display(18, relativeTo: .headline))
                            Text("삐약뱅크와 Apple Watch 사용법을 3D로 만나요")
                                .font(.caption)
                        }
                        Spacer(minLength: 0)
                    }
                    .foregroundStyle(PB.C.ink)
                    .padding(.horizontal, 16).padding(.vertical, 12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .sticker(PB.C.mint, radius: 22, depth: 4)
                    .contentShape(Rectangle())
                }.buttonStyle(.plain)
                .padding(.trailing, 4).padding(.bottom, 4)
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets())
            }
            Section {
                Text("근무 시간을 기록하고, 예상 수익을 확인하며 병아리의 방을 꾸미는 앱이에요. 실제 은행이나 급여 지급 서비스가 아니에요.")
            } header: { StickerHeader("어떤 앱인가요?") }
            .stickerRows()
            Section {
                Text("오늘 예상 수익과 보유 포인트는 홈에서 확인해요. 날짜별 근무 기록과 수익은 기록 탭에서 볼 수 있어요.")
                Text("시급 × 유급 근무 시간을 계산해요. 휴식은 제외하고, 1원 미만은 근무 전체에서 한 번 버림 처리해요. 자정을 넘으면 날짜별로 나누며 나눈 금액의 합계는 전체 금액과 같아요. 세금, 연장·야간 수당 등은 계산하지 않아요.")
                Text("기록 탭의 예상 주휴수당은 한 주 15시간 이상 근무했을 때 (주 근무시간 ÷ 40, 최대 1) × 8시간 × 그 주 평균 시급으로 계산한 세전 참고치예요. 예상 수익 합계에는 더하지 않으며, 실제 지급은 근로계약과 사업장에 따라 달라요. 월급날·정산 기간·목표 수익은 설정 → 급여 계산에서 정해요.")
                Text("꾸미기 보상은 시급·예상 수익과 별개예요. 휴식을 뺀 타이머 근무 10분에 100P, 하루 최대 4,800P까지 근무를 마칠 때 적립해요. 한도를 채운 뒤에도 근무 시간과 예상 수익은 계속 기록돼요. P는 방 꾸미기용 가상 포인트이며 현금 가치가 없어요.")
                Text("한국 시간 00시를 하루의 기준으로 삼고, 같은 날의 타이머 근무 시간을 합쳐 6초당 1P로 계산해요. 짧게 여러 번 근무해도 같은 날짜 안에서는 남은 초가 합산돼요. 날짜가 바뀌면 날짜별로 나눠 각 날짜의 한도를 적용해요.")
                Text("타이머를 오래 켜 둔 경우를 대비해 한 타이머의 보상 계산은 누적 유급 근무 24시간으로 제한해요. 그 뒤에도 근무 시간과 예상 수익은 계속 기록돼요. 보상을 다시 모으려면 근무를 마친 뒤 새로 시작해 주세요. 새로 시작해도 이미 사용한 하루 적립 한도는 초기화되지 않아요.")
                Text("직접 추가하거나 수정한 근무는 예상 수익에만 반영돼요. 이미 받은 포인트는 별도 보상 내역으로 남아 기록을 수정·삭제해도 유지되며, 같은 기록을 다시 추가해도 보상이 늘지 않아요.")
                Text("누적 타이머 보상 4,800P마다 한 레벨씩 자라요. 하루 한도 안에서 인정된 유급 근무 8시간에 해당해요. 포인트를 사용해도 레벨은 줄지 않아요.")
            } header: { StickerHeader("예상 수익과 포인트") }
            .stickerRows()
            Section {
                Text("Apple Watch의 시작·휴식·종료는 iPhone과 연결되어 있어야 해요. iPhone에 저장한 시급을 사용하며, iPhone의 확인을 받은 뒤 상태가 바뀌어요. 연결이 끊기면 마지막으로 받은 상태를 기준으로 예상치를 표시해요.")
                Text("iPhone 위젯은 5분 단위의 예상 수익을 표시해요. 실제 갱신 시점은 시스템이 정해요. 가장 최신 기록은 앱에서 확인해 주세요. 작은 위젯의 버튼으로 앱을 열지 않고 근무를 시작하거나 쉬고 다시 시작할 수 있어요. watchOS 컴플리케이션은 제공하지 않아요.")
                Text("근무 중에는 잠금화면과 다이나믹 아일랜드에 휴식을 뺀 근무 시간이 흐르고, 잠깐 쉬기·근무 마치기 버튼이 보여요. 근무 마치기는 기기 잠금을 해제해야 실행돼요. 잠금화면에 시급이 보이는 게 싫다면 설정 → 근무 설정에서 끌 수 있어요. Siri에게 ‘삐약뱅크 출근’, ‘삐약뱅크 퇴근’처럼 말해도 돼요.")
            } header: { StickerHeader("워치와 위젯") }
            .stickerRows()
            Section {
                Text("계정을 만들지 않아도 모든 핵심 기능을 사용할 수 있어요. 기록은 기기에 저장되니 앱을 지우기 전 CSV로 내보내 주세요. CSV는 열람·보관용이며 이 버전에서는 가져오기를 지원하지 않아요. 여러 기기 사이의 클라우드 동기화도 제공하지 않아요.")
            } header: { StickerHeader("내 기록 보관하기") }
            .stickerRows()
            Section {
                Text("홈에서 삐약이를 누르면 인사하거나 장착한 가구와 함께 놀아요. 꾸미기에서 장착한 가구에 따라 행동이 달라져요. 오른쪽 핀 버튼(갈 곳)을 누르고 한 곳을 고르면 삐약이가 그 자리로 걸어가고, 거기서 간식이나 소품을 살 수 있어요. Apple Intelligence가 켜진 iOS 27 이상 기기에서는 ‘말 걸기’ 버튼으로 ‘춤춰 줘’, ‘오늘 힘들었어’처럼 말을 걸 수도 있어요.")
            } header: { StickerHeader("삐약이와 놀기") }
            .stickerRows()
        }.stickerFormBackground()
            .navigationTitle("삐약뱅크 이용 안내").navigationBarTitleDisplayMode(.inline)
            .fullScreenCover(isPresented: $showingGuide) {
                UsageGuideView(mode: .replay) { showingGuide = false }
                    .environment(\.dynamicTypeSize, dynamicTypeSize)
            }
    }
}
