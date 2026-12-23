# 한 끼의 발견 · render-spring-ai

Spring Boot 4 MVC + Thymeleaf 기반의 AI 점심 메뉴 추천 서비스입니다.
음식 종류와 오늘의 취향을 선택하면 GPT-OSS 120B가 한국어 메뉴 세 가지와 추천 이유를 생성합니다.

## 기술 스택

- Java 21 / Spring Boot 4.0.11
- Spring MVC + Thymeleaf / Gradle (Groovy DSL)
- JDK HttpClient + Jackson: Groq OpenAI-compatible API 직접 호출 (Spring AI 및 별도 AI SDK 미사용)
- Docker 멀티 스테이지 빌드 / GitHub Actions → GHCR

## 요청 흐름

```text
Browser (Thymeleaf form)
  → POST /recommend
  → HomeController
  → GroqLunchService
  → POST https://api.groq.com/openai/v1/chat/completions
  ← JSON: choices[0].message.content
  ← Thymeleaf HTML (3개 메뉴)
```

모델: `openai/gpt-oss-120b`. 응답 형식은 Groq Structured Outputs(JSON Schema)를 사용합니다.
API 키는 서버 환경변수 `GROQ_API_KEY`에서만 읽어 HTTP Authorization 헤더에 넣으며, 프런트엔드 및 컨테이너 이미지에는 포함하지 않습니다.
실제 식당 검색이나 영양/의료 상담 기능은 제공하지 않습니다.

## Render 배포

1. 기존 Render Web Service (Docker)를 사용합니다. GitHub 저장소 `hyeon582/render-spring-ai`의 `main` 브랜치와 `./Dockerfile`을 연결하거나, GHCR 이미지 `ghcr.io/hyeon582/render-spring-ai:latest`를 사용합니다.
2. Render 대시보드 → 해당 서비스 → **Environment** → Add Environment Variable에서 다음 키를 추가합니다.

   | Key | Value |
   | --- | --- |
   | GROQ_API_KEY | [Groq Console](https://console.groq.com/keys)에서 발급받은 API 키 |

3. 저장 후 새 버전을 배포합니다. 이미지 기반 서비스는 새 GHCR 이미지가 준비된 뒤 최신 이미지를 다시 배포합니다.
4. 배포 URL에서 메뉴를 선택하고 추천 버튼을 누릅니다.

Spring Boot는 Render에서 제공하는 `PORT`를 사용하며 `0.0.0.0`에 바인딩합니다. 로컬 기본 포트는 8080, 컨테이너 기본 포트는 10000입니다.
API 키가 없어도 페이지 및 헬스체크용 GET /는 동작하지만 추천은 비활성화됩니다.

## 로컬 실행

Java 21과 Gradle 8.14.3이 설치되어 있고, 셸의 환경변수에 GROQ_API_KEY를 설정한 뒤:

```bash
gradle bootRun
```

http://localhost:8080 에 접속합니다.

테스트 및 JAR 생성:

```bash
gradle test bootJar
java -jar build/libs/app.jar
```

테스트는 로컬 가짜 Groq HTTP 서버를 사용하므로 실 API 키나 외부 API 호출이 필요하지 않습니다.

## Docker 실행

```bash
docker build -t render-spring-ai .
docker run --rm -p 10000:10000 --env GROQ_API_KEY render-spring-ai
```

호스트 셸의 GROQ_API_KEY 환경변수가 컨테이너로 전달됩니다.
http://localhost:10000 에 접속합니다.

Dockerfile은 Gradle로 테스트와 빌드를 수행한 뒤 비루트 JRE 이미지에서 JAR만 실행합니다.
main에 푸시하면 기존 GHCR 워크플로우가 이미지를 새로 빌드해 게시합니다. 익명으로 당겨오려면 GHCR 패키지 공개 여부를 확인하세요.

## 운영 참고

AI 호출에는 연결/요청 시간 제한과 출력 토큰 제한이 적용됩니다. API 오류 및 요청 한도 초과 시 사용자에게 안전한 오류 메시지를 표시합니다.
공개 데모에는 로그인이나 사용자별 호출 제한이 없으므로 장기 운영 시 접근 인증 또는 서버 측 rate limit과 Groq 사용량 관리를 추가하세요.

[Groq OpenAI Compatibility](https://console.groq.com/docs/openai) · [GPT-OSS 120B](https://console.groq.com/docs/model/openai/gpt-oss-120b)
