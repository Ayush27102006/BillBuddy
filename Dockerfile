FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src src
RUN mvn -B clean package
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/billbuddy.jar /app/app.jar
ENV TZ=Asia/Kolkata
USER 10001
EXPOSE 10000
ENTRYPOINT ["java","-XX:MaxRAMPercentage=55","-XX:ActiveProcessorCount=2","-jar","/app/app.jar"]
