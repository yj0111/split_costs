# 저장소에 들어 있는 Gradle wrapper(9.6)로 빌드한다. 로컬과 같은 Gradle 버전을 쓰기 위해서.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY . .
RUN ./gradlew bootJar --no-daemon -q

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
ENV SPRING_PROFILES_ACTIVE=postgres
# JWT_SECRET 은 필수 (32바이트 이상). 없으면 기동 단계에서 실패한다.
EXPOSE 8080
ENTRYPOINT ["java","-jar","app.jar"]
