# 서명키 관리

`release/LEVEL_UP_KIDS.apk` 는 릴리스 서명키로 서명되어 있습니다.

- 키 파일: `keystore/levelupkids-release.jks` (PKCS12, RSA 4096, 유효기간 약 27년)
- 비밀번호와 별칭: `keystore/keystore.properties`
- 인증서 SHA-256: `6facf1c8657485a139c23068a51f989bdc5055652af9d2fa72ce273be7d2e5d0`

## 반드시 지켜야 할 점

1. **두 파일은 Git 저장소에 커밋되지 않습니다** (`.gitignore` 처리). 대화창으로 별도 전달된 파일을 받아 안전한 곳 2곳 이상(예: 개인 클라우드 + USB)에 보관하세요.
2. 앱 업데이트 APK는 **반드시 같은 키로 서명**해야 기존 앱 위에 설치되고 데이터가 유지됩니다. 키를 잃어버리면 앱을 삭제 후 새로 설치해야 하며, 이때 휴대폰 데이터가 지워지므로 백업 파일로 복원해야 합니다.
3. 키 파일과 비밀번호를 다른 사람과 공유하지 마세요.

## 업데이트 빌드 방법

1. 받은 두 파일을 프로젝트의 `keystore/` 폴더에 넣습니다.
2. `app/build.gradle.kts` 의 `versionCode` 를 1 올리고 `versionName` 을 바꿉니다.
3. `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`
4. DB 구조를 바꾼 경우 Room Migration 을 반드시 추가해야 기존 데이터가 보존됩니다 (`app/schemas/` 기준).
