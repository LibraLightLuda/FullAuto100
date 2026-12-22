# FullAuto100 Android 1.6.1

STOVE 한국어 플레이크샵에서 사용자가 등록한 계정을 목록 순서로 최대 3개씩 병렬 처리하는 비공식 Android 앱입니다. FullAuto100 5.8.1의 미션, 슬롯, 뽑기 엔진을 사용합니다.

## 사용 순서

1. Android 9 이상에서 FullAuto100-Android-v1.6.1.apk를 설치합니다. Android 시스템 WebView가 다중 프로필을 지원해야 합니다. 지원하지 않는 기기에서는 연결을 차단합니다.
2. **계정 추가**에서 별명을 입력하고 STOVE 웹 화면에서 직접 로그인합니다. 비밀번호나 인증번호를 별명에 넣지 마세요. 로그인 유지가 필요하면 사이트에서 제공하는 옵션을 사용하세요.
3. **샵으로**를 눌러 로그인한 계정과 잔액을 확인한 뒤 **연결 확인**을 누릅니다. 계정을 추가할 때마다 별도의 WebView 프로필을 사용합니다. 플레이크샵의 로그인 정보에서 확인한 회원번호를 앱에서 SHA-256 해시로 저장해 중복 연결을 검사합니다. 기존 1.0.0 계정은 업데이트 후 처음 실행할 때 연결 정보를 확인합니다.
4. 계정 카드를 눌러 순서를 바꾸거나 단독 실행합니다. 체크된 계정만 **병렬 실행** 대상입니다. 로그인 관리에 들어갔다면 다시 연결 확인을 누르세요.
5. 확인창에서 순서와 사용량을 확인합니다. 확인창의 각 계정에 별도로 STOVE 포인트 경품 응모 체크박스가 있으며 매 실행마다 모두 해제된 상태로 시작합니다. 체크한 계정만 기회가 있을 때 사이트에 표시된 비용으로 최대 한 번 응모합니다.
6. **화면 잠금 중에도 실행**을 선택하고 **잠금 실행 중** 표시가 나타나면 전원 버튼으로 화면을 끌 수 있습니다. 실행 중에는 자동 화면 꺼짐을 막습니다. **전체 중지**나 뒤로 가기로 작업을 끝내면 화면 설정이 복원됩니다. 이미 전송한 요청은 취소할 수 없습니다.
7. 계정별 **최근 5회 기록**에서 결과를 확인합니다. 도움말의 **기록 저장**은 별명과 결과를 JSON 파일로 내보냅니다. 저장한 파일은 계정을 삭제해도 따로 남습니다.

## 계정 정보

- 계정 카드에서 **계정 정보 → 계정 정보 조회**를 누릅니다. [인벤 원문](https://www.inven.co.kr/board/lostark/4821/105682)의 항목을 기준으로 로스트아크 누적 시간과 2017년부터 조회 시점까지 STOVE 전체 결제를 구분합니다. 시간 환산은 1개월 30일, 1년 360일입니다.
- 총액과 건수, 평균, 첫 결제와 최근 결제, 최대 단일 결제를 표시합니다. **연도 / 월별 / 수단 / 내역**에서 금액과 건수, 비중 또는 개별 거래를 봅니다. 월별 상위 5개 아래에서 전체 기간을 펼칠 수 있습니다. 내역은 20건씩 표시합니다.
- 마지막으로 확인한 결과를 기기의 앱 전용 저장소에 보관합니다. 다시 열면 그대로 표시하고 **새로고침**을 누른 경우에만 재조회합니다. 계정 확인 실패, 중간 페이지 오류, 조회 취소 시 기존 기록을 유지합니다. 계정을 삭제하거나 다른 회원으로 다시 연결하면 이전 기록이 지워집니다.
- 연도별 막대그래프는 첫 결제 연도부터 조회 연도까지 표시합니다. 도넛 차트에는 가장 많이 사용한 결제 수단의 금액 비중을 표시합니다. 다섯 종류를 넘으면 상위 네 수단과 그 외로 묶습니다. 상세 탭에서는 모든 수단을 확인합니다.
- **요약 복사**는 누적 플레이 시간, 전체 결제 금액·건수·평균과 연도별 합계까지 담습니다. **전체 공유**에는 월별·수단별 분석과 개별 결제 일시·수단·금액까지 들어갑니다. 길게 누르거나 15만 자를 넘으면 TXT 파일을 공유합니다. 공유 문안에는 캐릭터명과 계정 별명, 회원번호, 주문번호를 넣지 않습니다.
- **계정 정보 조회**와 **새로고침**은 로그인한 계정의 캐릭터 목록에서 원정대를 찾아 전투력순으로 표시합니다. **원정대 갱신**으로 캐릭터 정보만 다시 조회할 수 있습니다. 앱에서 공식 홈페이지 대표 캐릭터를 변경하지 않습니다.
- 전투력이 같으면 장착 아이템 레벨이 높은 순서, 그다음 캐릭터명 순서로 표시합니다. 전투력이 공개되지 않은 캐릭터는 목록 끝에 표시합니다. 기존 버전에서 직접 입력한 캐릭터는 자동 조회에 사용하지 않습니다. 기기에 계정 통계만 있으면 계정 정보를 열 때 원정대를 자동 조회합니다.
- 캐릭터를 좌우로 넘기거나 가운데 페이지 번호를 눌러 이동하세요. **자세히 보기**에서 외형, 능력치, 각인, 아크 패시브 등 전투정보실이 제공한 정보를 표시합니다. 상세 정보가 없는 캐릭터도 목록에 남습니다. 기기의 앱 캐시가 비워지면 외형 이미지는 다시 내려받습니다.
- 계정 정보 조회 중에는 포그라운드 서비스와 가상 화면을 사용합니다. 홈으로 이동하거나 화면을 잠가도 계속 처리합니다. 가상 화면을 지원하지 않는 경우 화면 유지 모드가 적용됩니다. 앱 강제 종료, 프로세스 종료, 기기 절전 정책으로 중단될 수 있습니다. 앱의 화면 캡처 제한을 해제했습니다.
- 사이트가 제공한 결제 내역 기준입니다. 로스트아크 전용 지출이나 환불 차감 후 실지출과 다를 수 있습니다. 로그인 만료, 페이지 구조나 권한 변경 시 조회가 제한될 수 있습니다.

## 비밀번호 자동완성

Android 기기 설정에서 삼성 패스, Google 비밀번호 관리자 등 사용할 자동완성 서비스를 선택하세요. STOVE 로그인 입력란을 누르면 호환되는 서비스가 저장된 계정을 제안합니다. 첫 로그인 후 플레이크샵에서 **연결 확인**을 누르면 앱이 자동완성 세션 완료를 알립니다. 저장 제안이 표시되면 사용자가 승인해야 합니다.

저장과 자동완성 가능 여부는 선택한 서비스와 STOVE WebView 로그인 방식에 따라 달라집니다. 계정별 WebView 프로필은 분리되어 있고, 같은 STOVE 로그인 화면에는 비밀번호 관리자가 저장된 계정 여러 개를 표시할 수 있습니다. 연결할 계정을 선택하세요. FullAuto100 자체에는 비밀번호를 저장하지 않습니다.

## 처리 범위

- 최대 3개 계정을 동시에 실행합니다. 완료된 자리에 대기 계정을 투입하며, 각 계정의 미션·슬롯·뽑기는 순서대로 실행합니다.
- 데일리 미션, 인기 게시글, 설문, 클릭 배너를 순서대로 처리합니다. 설문에서는 기존 선택을 보존하고 제출을 위해 필요한 선택을 자동으로 추가합니다. 미션 달성 표시와 수령 완료를 구분해 아직 활성화된 받기 버튼을 수령합니다. 앱 로그인, 게임 설치, 구매 등 별도 행동은 건너뜁니다.
- 미션 후 슬롯 조건과 참여권을 확인하고 최대 5회 사용합니다. 100 플레이크 뽑기는 당일 30회까지 남은 만큼만 진행합니다. 계정당 최대 3,000 플레이크이며 1,000 뽑기는 실행하지 않습니다. 결과창과 받을 수 있는 누적 보상을 확인합니다.
- 한 계정에서 로그인이 만료되거나 페이지가 바뀌면 해당 계정에 확인 필요 사유를 기록하고 다음으로 넘어갑니다. 초기 대기는 45초, 엔진 시작 후 계정별 제한은 20분입니다. 앱 종료 후 미완료 작업을 자동 재실행하지 않습니다.
- 화면 잠금 모드에서는 앱 전용 가상 화면과 포그라운드 서비스가 WebView를 유지합니다. 실행 중에는 계정 단위로 CPU 절전 방지 잠금을 잡고 종료할 때 해제합니다. 기기별 백그라운드 제한, 절전 정책, 앱 강제 종료, 네트워크 중단에 따라 멈출 수 있습니다.
- 가상 화면을 준비하지 못하면 작업을 보내기 전에 화면 유지 모드로 전환합니다. 화면 유지 모드는 앱을 열어 두세요. 이 모드에서 수동 잠금 등으로 앱이 대기 상태가 되면 현재 계정을 중단으로 기록하고, 복귀 시 남은 계정부터 이어갑니다.
- 각 계정의 실제 회원번호를 확인한 뒤 엔진을 시작합니다. 이미 연결된 회원번호, 현재 실행에서 처리한 회원번호, 등록 시점과 다른 로그인, 확인할 수 없는 회원번호는 처리하지 않습니다. 사이트의 로그인 화면 구조가 변경되면 계정 확인이 제한될 수 있습니다.
- 계정별 쿠키와 웹 데이터는 기기 WebView의 개별 프로필에 저장합니다. 앱은 별명, 순서, 선택, 최근 요약을 저장합니다. 삭제 시 사용 중이던 프로필은 쿠키 및 웹 저장소 정리를 요청하고 다음 앱 프로세스 시작 시 프로필 삭제를 재시도합니다. 사이트 세션 만료 정책에 따라 재로그인이 필요합니다.
- 앱을 열 때 하루 한 번 GitHub의 Android 릴리즈를 확인합니다. **도움말 → 업데이트 확인**에서 즉시 확인할 수도 있습니다. 새 버전이 나오면 **다운로드 및 설치**를 누르세요. APK의 SHA-256, 앱 ID, 빌드 버전과 서명 인증서를 확인한 뒤 Android 설치 화면을 엽니다. 첫 설치 요청 시 Android에서 FullAuto100의 **이 출처 허용**을 켜고 돌아오세요. [Android 공개 릴리즈](https://github.com/LibraLightLuda/FullAuto100/releases)

## 구현과 원본의 관계

| 원본 | Android 구현 |
| --- | --- |
| outputs/stove-100.js 및 동일한 확장 engine.js | Gradle syncEngine이 원본 JS 한 개를 assets에 복사합니다. |
| background.js, bridge.js | Shop.java, mobile.js가 웹 화면을 준비하고 미션 창 정리, 상태 조회, 중복 실행 차단을 담당합니다. 앱에 JavaScriptInterface를 등록하지 않습니다. |
| popup.html, popup.js | MainActivity.java, Accounts.java, RunQueue.java가 로그인, 순서, 진행 상황, 결과와 중지를 담당합니다. |
| update.js, Windows 설치 프로그램 및 빌드 스크립트 | Releases.java와 build-release.ps1이 Android 릴리즈 확인과 APK 서명 검증을 담당합니다. |
| 기존 테스트와 CI | 기존 npm 테스트를 유지하고 모바일 브리지 모의 화면 및 JVM 테스트를 추가했습니다. |

## 빌드와 검사

JDK 17, Android SDK 36, Build Tools 36.0.0, PowerShell 7을 사용합니다. ZIP은 루트의 outputs와 android를 함께 유지해야 합니다. Android Studio에서는 android 폴더를 엽니다.

```powershell
# 저장소 또는 소스 ZIP 최상위
npm ci
npx playwright install chromium
npm test
npm run test:browser
node android/tests/mobile.cjs
node android/tests/stats.cjs
node android/tests/roster.cjs
Set-Location android
./gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./build-release.ps1
```

릴리스 빌드는 Windows에서 사용자 홈의 .android/fullauto100-signing 폴더에 서명 키와 현재 사용자 DPAPI로 보호한 암호를 보관합니다. 업데이트 설치를 위해 동일한 키를 유지해야 합니다. 다른 PC에서 새 키를 만들면 기존 설치 위에 업데이트할 수 없습니다. 소스 ZIP에는 키와 암호가 없습니다.

## 검증 범위와 기기 점검

원본 npm 검사, Chromium 회귀 검사, 390 × 560 모바일 모의 페이지와 JVM 테스트, Android Lint 및 서명·정렬·내장 엔진 SHA-256 검증을 수행했습니다. 모의 테스트는 외부 요청을 가로채며 실제 플레이크를 사용하지 않습니다.

Chromium 모의 프로필 4개에 회원번호 3개를 사용해 순서와 중복 차단을 확인했습니다. Robolectric에서 가상 화면 생성, 앱 대기 및 복귀, CPU 절전 방지 잠금 해제와 화면 유지 설정을 검사했습니다. 실제 Android 기기의 잠금 상태에서 STOVE 계정별 보상 수령은 검증 전입니다.

화면 개편에는 Damir Sokolovsky의 [Unslop](https://heydamir.design/unslop) 가이드(CC BY 4.0)를 적용했습니다.

### 홈 화면 이미지

앱 전용 이미지를 ImageGen으로 제작했습니다. 앱 리소스는 `app/src/main/res/drawable-nodpi/flake_capsule_hero.webp`에 있습니다.

> Create original wide 2.7:1 3D illustration for the header of a Korean Android utility for Playflake missions and draws. Color reference in words: light aquatic mint and powder blue, pastel pastel lilac, a tiny pale peach accent, with the approachable look of a capsule toy shop. Three small frosted, translucent, round toy capsules, each with an obvious seam. One foreground mint capsule contains a flat ice-blue six-point snowflake made from molded translucent resin; the others have lilac and powder-blue plastic. Group them on the far right 44% against a soft very pale icy aqua RGB 220,245,244 matte stage, left 56% entirely empty with low variation for app text. The objects cast very soft realistic shadows, rounded highlights and contact reflections, with polished creditable material, no glitter, no coin, no metal, no currency, no gambling references, no machine, no holiday gifts, no logo, no UI, no text. Prioritize a clean, bright, small-scale toy-capsule look with readable silhouettes at Android header size. Keep the subject away from top, bottom and right edges, and minimize the number of objects. Original objects and composition, do not reproduce an existing art asset.
