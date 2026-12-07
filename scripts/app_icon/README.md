# 앱 아이콘

iOS·watchOS 앱 아이콘은 앱 속 삐약이와 같은 원본 모델로 만듭니다. `RenderChick.swift`가 `PiyakScene.swift`의 SceneKit 모델을 Mac에서 바로 그려 투명 배경 원본을 만들고, `make_icons.py`가 배경과 반짝이를 합성합니다. 외부 3D 모델이나 이미지는 쓰지 않습니다.

## 결과물

| 파일 | 용도 |
|---|---|
| `PiyakBank/Assets.xcassets/AppIcon.appiconset/AppIcon_1024.png` | 기본 아이콘 · App Store |
| `PiyakBank/Assets.xcassets/AppIcon.appiconset/AppIcon_1024_dark.png` | iOS 18 이상 다크 모드 |
| `PiyakBank/Assets.xcassets/AppIcon.appiconset/AppIcon_1024_tinted.png` | iOS 18 이상 틴티드 (흑백 원본에 시스템이 색을 입힘) |
| `PiyakWatch Watch App/Assets.xcassets/AppIcon.appiconset/AppIcon_1024.png` | watchOS (원형 마스크에 맞춘 구도) |

모두 1024×1024, 알파 채널 없는 RGB PNG입니다. `scripts/check_release_assets.py`가 네 이미지의 규격과 기본·다크·틴티드 슬롯을 모두 검사합니다.

2026-12-04에 1.2의 새 삐약이 체형으로 다시 그렸습니다. 그 전 아이콘은 2026-09-28에 개발자가 제공한 `PiyakBank_AppIcon.zip`의 PNG(Blender 렌더링)였습니다.

## 다시 만들기

일반 빌드는 저장소의 완성된 PNG를 사용하므로 다시 그릴 필요가 없습니다. 모델이나 구도를 바꿨을 때만 저장소 루트에서 실행합니다. 팬이 없는 노트북에서는 앱 빌드·시뮬레이터와 동시에 실행하지 않습니다.

```sh
xcrun swiftc PiyakBank/Views/PiyakScene.swift scripts/app_icon/RenderChick.swift -o /tmp/piyak-icon-chick
/tmp/piyak-icon-chick /tmp/piyak-icon-master.png        # 2400px 투명 배경 원본, 몇 초
pip install pillow numpy                                # 합성에만 필요 (가상 환경 권장)
python3 scripts/app_icon/make_icons.py /tmp/piyak-icon-master.png
python3 scripts/check_release_assets.py
```

`piyak-icon-chick`에 `--preview`를 붙이면 640px로 빠르게 구도만 확인할 수 있습니다.

- 구도·조명은 `RenderChick.swift` 위쪽 상수(`camera`, `turnDegrees`, `lights`, `ambient`)에서, 배경색·반짝이는 `make_icons.py`의 `LIGHT`, `DARK`, `SPARKLES`에서 바꿉니다.
- `render_chick.py`는 이전 방식(Android로 내보낸 메시를 Blender Cycles로 렌더링)입니다. Android 장면이 새 모델로 내보내지지 않은 동안에는 옛 삐약이가 나오므로 쓰지 않습니다.
- `scripts/GenerateAssets.swift`는 앱 아이콘을 덮어쓰지 않습니다.
- Android·Wear OS 런처 아이콘(`piyak_icon.png`)은 이 과정에 포함되지 않아 이전 아이콘을 그대로 씁니다.
- 아이콘은 빌드에 포함되므로, 바꾼 뒤에는 새 빌드를 올려야 App Store에 반영됩니다.

## 실행 화면(스플래시)

실행 화면은 `Info.plist`의 `UILaunchScreen`으로 정합니다. 배경은 `LaunchBackground` 색, 가운데 그림은 `splash_logo` 이미지 세트입니다. `splash_logo`는 앱 속 마스코트와 같은 그림을 200pt 크기(1x·2x·3x)로 뽑은 것으로, `scripts/GenerateAssets.swift`가 미리보기와 함께 다시 만듭니다. iOS는 실행 화면을 캐시하므로 바꾼 뒤 시뮬레이터나 기기에서 예전 화면이 보이면 앱을 지우고 다시 설치합니다.
