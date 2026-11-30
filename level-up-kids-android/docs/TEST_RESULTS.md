# 기능별 테스트 결과

- 실행일: 2026-11-30
- 결과: **자동 테스트 30개 전부 통과 (실패 0)**, 릴리스 APK 빌드 및 서명 검증 통과
- 실행 명령: `./gradlew testDebugUnitTest` (화면 캡처 포함: `./gradlew recordRoborazziDebug`)

## 테스트 방식과 한계 (먼저 읽어 주세요)

| 구분 | 방법 | 신뢰 수준 |
|---|---|---|
| 비즈니스 로직 (적립, 한도, 차감, 정산, 용돈, 백업) | Robolectric 위에서 **실제 Room(SQLite) DB 파일과 DataStore 파일** 사용 | 높음 |
| 앱 종료/재부팅 후 복원 | DB와 설정 파일을 닫은 뒤 새 인스턴스로 다시 열어 프로세스 재시작을 재현. 테스트용 시계로 시간 경과 시뮬레이션 | 높음 (실제 재부팅은 미수행) |
| 화면 흐름, 다크모드 | 실제 `MainActivity` 를 Robolectric 에서 실행, 버튼 클릭과 PIN 입력으로 조작, 렌더링 픽셀 확인 | 중간~높음 |
| 실기기 설치/실행 | **수행하지 못함**. 개발 서버에 하드웨어 가상화(KVM)가 없어 Android 에뮬레이터를 실행할 수 없었습니다 | 미검증 |

Robolectric 은 JVM 위에서 Android 프레임워크를 재현하는 공식 테스트 도구입니다. 실제 기기와 거의 같지만 삼성 One UI 고유 동작(배터리 최적화, 알림 표시 방식)은 재현하지 못합니다. 아래 "실기기 확인 체크리스트"를 설치 후 한 번 확인해 주세요.

## 요구사항 13장 20개 항목

| # | 항목 | 결과 | 테스트 | 검증 내용 |
|---|---|---|---|---|
| 1 | 미션 완료 요청 및 승인 | 통과 | `t01_requestThenApprove_statusFlow`, `t01b_reject...`, UI `fullFlow_lightMode` | 요청 → 승인 대기 → 승인 완료, 승인 일시 기록. 반려 시 사유 저장 후 재요청 가능. 실제 화면에서 요청 버튼 → PIN → 승인 |
| 2 | 승인 후 게임 시간 적립 | 통과 | `t02_approvalCreditsMinutes_andLedger`, UI | 10분 + 5분 = 15분 적립, 거래 내역 2건. 화면 잔액 0 → 10분 표시 |
| 3 | 동일 미션 중복 적립 방지 | 통과 | `t03_duplicateApproval_isBlocked` | 같은 요청 2번 승인 시 "이미 처리된 요청", 적립 5분 유지 |
| 4 | 하루 반복 횟수 제한 | 통과 | `t04_dailyLimit_onePerDay_resetsNextDay` | 하루 1회 미션 2번째 요청 거부 (승인 대기 중에도 거부), 다음 날 가능 |
| 5 | 주간 반복 횟수 제한 | 통과 | `t05_weeklyLimit_twicePerWeek` | 주 2회 미션 3번째 요청 거부 |
| 6 | 180분 최대 적립 제한 | 통과 | `t06_weeklyCap_180`, `t07b_partialCredit_atCapBoundary` | 보상 합계 200분 → 적립 180분. 170분 상태에서 10분 미션 → 정확히 180분 |
| 7 | 180분 초과 미션 완료 기록 유지 | 통과 | `t07_overCap_completionStillRecorded` | 한도 도달 후 승인 시 상태 `승인 완료`, 적립 0분, "성취 기록" 안내, 거래 내역 `한도 도달` |
| 8 | 10분 사용 및 잔액 차감 | 통과 | `t08_use10Minutes_deductsBalance`, `t08b_finishEarly...` | 30분 중 10분 사용 → 잔액 20분. 30분 승인 후 12분 10초에 종료 → 12분만 차감 |
| 9 | 잔액 부족 시 사용 차단 | 통과 | `t09_insufficientBalance_blocksStart`, `t09b_availableNeverNegative...`, UI | 5분 보유 시 10분 시작 거부. 사용 후 승인 취소해도 잔액 0 (음수 없음). 화면에서 15분 선택 시 부족 안내 |
| 10 | 타이머 일시정지와 재시작 | 통과 | `t10_timer_pauseResume_excludesPausedTime` | 5분 사용 → 30분 일시정지 → 7분 사용: 남은 시간 8분, 차감 12분 |
| 11 | 앱 종료 후 타이머 복원 | 통과 | `t11_timerRestoredAfterAppKilled` | 일시정지 상태로 종료 → 재실행 시 일시정지 유지. 진행 중 종료 → 재실행 시 꺼져 있던 시간까지 정확히 반영. 꺼진 동안 시간 종료 → 정확한 종료 시각으로 마감, 승인한 20분만 차감 |
| 12 | 재부팅 후 데이터 복원 | 통과 (시뮬레이션) | `t12_t16_allDataSurvivesProcessRestart_reboot`, `t12b_bootReceiver_reschedulesTimerAlarms` | 디스크에서 새로 열어 전체 데이터 비교 일치. 부팅 완료 이벤트 수신 시 진행 중 타이머 알람 3개(5분 전, 1분 전, 종료) 재등록 |
| 13 | 주간 정산 후 수동 리셋 | 통과 | `t13_settlement_thenManualReset`, `t13b...`, UI `darkMode_rendersDarkTheme` | 8일이 지나도 자동 리셋 없음. 정산 수치(적립 20, 사용 5, 미사용 15, 완료 2) 정확. 리셋 후 0분, 반복 횟수 초기화. 타이머 진행 중 리셋 차단. 화면에서 확인 문구 → PIN → 최종 확인으로 2주차 생성 |
| 14 | 리셋 후 과거 기록 보존 | 통과 | `t14_reset_preservesPastRecords` | 완료 기록, 사용 기록, 거래 내역, 1주차 요약과 코멘트, 미션, PIN, 프로필, 성장 기록 유지 |
| 15 | 리셋 후 용돈 잔액 유지 | 통과 | `t15_reset_keepsAllowance`, `t15b_allowanceRules...` | 현금 1,800원 / 저축 2,000원 유지. 추가 보상 3,000원·총액 8,000원 상한, 지갑 대조, 기록 취소, 레고 40,000원 중 15,000원 = 37.5% |
| 16 | 앱 재실행 후 데이터 유지 | 통과 | `t12_t16_...`, `t11_...` | 프로필, 주차, 잔액, 용돈, 칭찬 메시지, 설정, PIN 모두 유지 |
| 17 | 백업 및 복원 | 통과 | `t17_backupAndRestore_withIntegrityCheck` | 전체 삭제 후 복원 시 데이터 완전 일치. 변조 파일(체크섬 불일치), 비 JSON, 다른 형식, 참조 오류, 진행 주차 중복 모두 거부 |
| 18 | 부모 PIN 보호 | 통과 | `t18_pin_hashedNotPlaintext...`, UI `fullFlow_lightMode` | 저장 파일에 PIN 평문 없음(PBKDF2 해시). 틀린 PIN 거부, 5회 실패 시 잠금, 잠금 중 올바른 PIN도 거부. 화면에서 틀린 PIN 입력 시 오류 표시 |
| 19 | 다크모드 화면 표시 | 통과 | UI `darkMode_rendersDarkTheme`, `lightMode_isLight` | 시스템 다크모드에서 배경 픽셀 밝기 측정으로 어두운 테마 확인. 화면 캡처 `app/screenshots/2x_*_dark.png` |
| 20 | 실제 APK 설치 및 실행 | **부분** | 빌드 검증 | 릴리스 APK 빌드 성공, `apksigner verify` 통과(v2 서명), `zipalign` 통과, 패키지 정보 확인. **실기기 설치와 실행은 미검증** (위 한계 참고) |

추가 테스트: 기본 미션 18개와 기본값(혼자 잠들기 비활성화 등) 생성 확인, 미션 수정·보관·검증 및 변경 이력 기록, 이월 기능(기본 끔, 켜면 25분 이월)

## APK 검증 정보

```
파일: release/LEVEL_UP_KIDS.apk (약 21MB)
패키지: kr.levelupkids.app  버전: 1.0.0 (1)
minSdk 29 (Android 10) / targetSdk 35 (Android 15)
서명: APK Signature Scheme v2, CN=LEVEL UP KIDS
인증서 SHA-256: 6facf1c8657485a139c23068a51f989bdc5055652af9d2fa72ce273be7d2e5d0
권한: 알림, 정확한 알람(타이머), 부팅 완료 수신
```

## 실기기 확인 체크리스트 (설치 후 5~10분)

1. 설치 후 실행 → 이름/PIN 설정 → 홈 화면 표시
2. 미션 하나 "완료했어요!" → 부모 버튼 → PIN → 미션 승인 → 홈에서 적립 시간 증가
3. 게임시간 → 10분 → PIN → 타이머 시작, 알림창에 남은 시간 표시
4. 앱을 완전히 종료(최근 앱에서 밀기) 후 다시 열기 → 남은 시간이 이어지는지
5. 휴대폰 재시작 후 앱 열기 → 기록과 남은 시간이 유지되는지
6. 타이머를 1분으로 시작해 화면을 끈 상태로 종료 알림이 오는지 (늦게 오면 INSTALL.md 4장 배터리 설정)
7. 휴대폰 설정에서 다크 모드를 켜고 화면 확인

문제가 있으면 어떤 단계에서 무엇이 보였는지 알려 주시면 수정하겠습니다.
