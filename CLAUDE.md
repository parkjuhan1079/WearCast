# WearCast — Claude Code 작업 규칙

이 파일은 Claude Code가 매 작업마다 자동으로 읽는 규칙이다. 전체 기능 명세와 알고리즘은 @docs/PLAN.md, 단계별 작업 순서는 @docs/STEPS.md 에 있다.

## 프로젝트
- 날씨 기반 옷장 관리·코디 추천 Android 앱 (기초모바일프로그래밍 개인 텀 프로젝트)
- 작성자는 Android 입문자(대학교 2학년)다. 1:1 미팅에서 코드를 직접 설명해야 하므로 **수업 수준에서 이해할 수 있는 코드**로 작성한다.

## 반드시 지킬 것
- **언어는 Java만 사용한다.** Kotlin 소스 파일(.kt)을 만들지 않는다. (Gradle 스크립트 build.gradle.kts는 Kotlin DSL이어도 된다.)
- 패키지: `com.juhan.wearcast`
- minSdk 26, 화면은 XML 레이아웃 + Activity/Fragment. Jetpack Compose는 쓰지 않는다.
- 뷰 접근은 ViewBinding을 사용한다.
- 허용 라이브러리: AndroidX(AppCompat, Material, ConstraintLayout, RecyclerView, ViewPager2, Fragment, Lifecycle/LiveData/ViewModel, Room), Retrofit 2 + Gson 컨버터, play-services-location, JUnit. **이 밖의 라이브러리는 추가하기 전에 먼저 물어본다.**
- Room 작업과 네트워크 호출은 메인 스레드에서 하지 않는다. DB는 ExecutorService, 네트워크는 Retrofit `enqueue()`를 쓰고 결과는 LiveData로 화면에 전달한다.
- 시간은 `java.time`을 쓰고, API의 UTC 시간은 `ZoneId.of("Asia/Seoul")`로 변환한다.
- API 키는 `local.properties`의 `OPENWEATHER_API_KEY` 값을 `BuildConfig.OPENWEATHER_API_KEY`로 읽는다. **키를 소스 코드, 로그, 커밋에 절대 넣지 않는다.**
- API 응답의 선택 필드(`wind.gust` 등)는 null일 수 있으므로 항상 null 처리한다.
- 테스트는 실기기 없이 에뮬레이터와 JUnit으로만 한다.

## 패키지 구조
```
com.juhan.wearcast
├─ ui        화면: Activity, Fragment, Adapter (표시와 입력만)
├─ data      Retrofit 인터페이스·응답 모델, Room(AppDatabase, Entity, DAO), Repository
├─ domain    순수 Java 로직: WeatherAnalyzer, OutfitRecommender, LaundryCalculator, ColorRules, ClothingCatalog
└─ util      LocationHelper, Clock
```
- `domain` 패키지에는 Android 코드(Context, Log 등)를 넣지 않는다. 그래야 JUnit(`app/src/test`)으로 테스트할 수 있다.
- 숫자 기준(보온 지수, W(T) 표, 세탁 권장 횟수, 가중치, 색 규칙)은 docs/PLAN.md 4장을 그대로 따른다. 바꿔야 하면 먼저 물어본다.
- 고정 데이터(세부 종류 표, 기본 옷장, 관리법 문구)는 `app/src/main/assets/`의 JSON으로 둔다.

## 작업 방식
- 한 번에 docs/STEPS.md의 **한 단계만** 작업한다.
- 작업이 끝나면 빌드로 확인한다: `.\gradlew assembleDebug` (domain 로직을 바꿨으면 `.\gradlew testDebugUnitTest`도). 빌드가 실패하면 고치고 다시 빌드한다.
- 빌드용 JDK는 `C:\Program Files\Android\Android Studio1\jbr` 이다. (`Android Studio\jbr`는 비어 있어 쓰지 않는다.) JAVA_HOME이 잘못돼 있으면 명령 앞에서 `$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio1\jbr'`로 지정하고 빌드한다.
- 작업이 끝나면 **한국어로** 정리한다: 만든·바꾼 파일, 각 클래스가 하는 일, 내가 에뮬레이터에서 확인할 것.
- 커밋은 내가 확인한 뒤에 하라고 할 때만 한다. 커밋 메시지는 한국어로 `[단계 N] 내용` 형식.
- 내가 이해하기 어려운 부분(콜백, LiveData, Room 등)은 코드에 짧은 한국어 주석을 단다.
