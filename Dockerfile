FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
COPY frontend frontend
RUN mvn -B -DskipTests clean package

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
RUN addgroup -S campus && adduser -S campus -G campus && mkdir logs && chown campus:campus logs
COPY --from=build /build/target/smartcampus-*.jar app.jar
USER campus
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/app.jar"]
