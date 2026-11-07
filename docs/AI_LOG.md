# AI 활용 기록

과제 조건("Plan to use AI agents first")에 따라 코드는 AI 에이전트(Claude Code)가 먼저 작성하고, 나는 요구사항 정의·결과 확인·수정 지시를 맡았다. 단계마다 아래에 기록한다.

| 날짜 | 단계 | 사용 도구 | 요청 요약 | 결과 | 생긴 문제와 해결 | 내가 직접 한 일 |
|---|---|---|---|---|---|---|
| 2026-11-07 | 준비 | Claude(채팅) | 계획서를 바탕으로 작업 규칙(CLAUDE.md)과 단계별 요청문(docs/STEPS.md) 작성 | 시작 키트 완성 | - | 개발 환경 설치(Android Studio, 에뮬레이터, Git, Claude Code), API 키 발급, GitHub 비공개 저장소 연결 |
| 2026-11-07 | 1단계 프로젝트 뼈대 | Claude Code | Gradle 라이브러리·ViewBinding·BuildConfig(API 키), 권한, 패키지 구조, 하단 메뉴 4개 + 오늘 탭 ViewPager2 | 빌드 성공, 하단 메뉴·스와이프 동작 | 시스템 JAVA_HOME이 JDK 설치 파일(.exe)을 가리켜 빌드 실패 → AI가 Android Studio 내장 JDK로 우회 빌드 | 원인 확인 후 JAVA_HOME을 Android Studio1\jbr로 직접 수정, CLAUDE.md에 JDK 경로 규칙 추가, 에뮬레이터에서 동작 확인 |
| 2026-11-07 | 2단계 날씨 API + 홈 화면 | Claude Code | Retrofit으로 Current·Forecast·Air Pollution 호출(data 계층), LocationHelper(현재 → 저장 → 서울), Geocoder 동네 이름, 홈 화면(기온·체감·습도·풍속·돌풍·최저/최고·미세먼지 한국 등급), 10분 캐시, 당겨서 새로고침, 오류 + 재시도 | 빌드·JUnit 통과(미세먼지 등급, 오늘 최저/최고). 제주·부산·강남·해운대로 위치 바꿔 동네 이름·날씨 바뀜 확인 | ① 위치를 바꿔도 "중구 태평로1가"(서울 기본값)만 나옴 → 에뮬레이터의 geo fix는 GPS로만 들어오는데 BALANCED 요청은 GPS를 안 켬. ② 수정 후 "동구 성남동"(대전, PC 인터넷 기준 네트워크 위치)만 나옴 → 대략적 위치(COARSE) 권한은 Android 12부터 위치를 10분에 한 번만 갱신. 디버그 로그(WearCastLoc)와 adb로 원인 확인 → GPS 우선 요청(5초) + ACCESS_FINE_LOCATION 추가로 해결 | SwipeRefreshLayout 추가와 FINE 권한 추가 승인(PLAN.md 6장 수정), 에뮬레이터에서 위치 문제 발견·재현 조건 정리, 로그 기반 디버깅 지시, 해운대 위치로 최종 확인 |
