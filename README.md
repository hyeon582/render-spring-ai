# render-spring-ai

Spring Boot 4 기반의 간단한 MVC + Thymeleaf 예제입니다.
브라우저에서 `/`에 접속하면 **hello render!** 페이지가 표시됩니다.

## 기술 스택

- Java 21
- Spring Boot 4.0.11
- Spring MVC + Thymeleaf
- Gradle 8.14.3 (Groovy DSL)
- Docker 멀티 스테이지 빌드

## 로컬 실행

Java 21과 Gradle 8.14.3이 설치되어 있다면:

```bash
gradle bootRun
```

웹 브라우저에서 http://localhost:8080 에 접속합니다.

테스트 및 JAR 생성:

```bash
gradle test bootJar
java -jar build/libs/app.jar
```

## Docker 실행

Docker만 설치되어 있으면 별도의 Java/Gradle 설치 없이 빌드할 수 있습니다.

```bash
docker build -t render-spring-ai .
docker run --rm -p 10000:10000 render-spring-ai
```

http://localhost:10000 에 접속합니다.

첫 번째 단계에서는 Gradle로 테스트를 실행하고 실행 가능한 JAR를 생성합니다.
두 번째 단계에서는 JRE 이미지에 JAR만 복사하고 비루트 사용자로 실행합니다.

## Render 배포

1. Render에서 New → Web Service를 선택합니다.
2. GitHub 저장소 `hyeon582/render-spring-ai`를 연결합니다.
3. Branch를 `main`, Language/Runtime을 Docker로 지정합니다.
4. Dockerfile Path를 `./Dockerfile`로 설정합니다 (Root Directory는 비워 둡니다).
5. 별도의 Build Command나 Docker Command를 설정하지 않고 배포합니다.
6. 배포된 서비스의 URL에 접속합니다.

Spring Boot는 Render에서 제공하는 `PORT` 환경 변수를 사용하며, 모든 네트워크 인터페이스(`0.0.0.0`)에서 요청을 받습니다. 로컬 Gradle 실행 시 기본 포트는 8080이고 Docker 컨테이너의 기본 포트는 10000입니다.

GitHub Actions 워크플로우는 필요하지 않습니다.
