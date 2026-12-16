# Um build para os dois serviços; cada um tem o seu estágio final
FROM maven:3.9.9-eclipse-temurin-17 AS build

WORKDIR /app

COPY pom.xml .
COPY config-contract/pom.xml config-contract/
COPY config-service-api/pom.xml config-service-api/
COPY config-client-starter/pom.xml config-client-starter/
COPY config-demo-app/pom.xml config-demo-app/

COPY config-contract/src config-contract/src
COPY config-service-api/src config-service-api/src
COPY config-client-starter/src config-client-starter/src
COPY config-demo-app/src config-demo-app/src

# Os testes rodam fora da imagem (./mvnw verify)
RUN mvn clean package -DskipTests -B

FROM eclipse-temurin:17-jre AS runtime-base
WORKDIR /app
RUN addgroup --system spring && adduser --system spring --ingroup spring
USER spring:spring
ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]

FROM runtime-base AS demo
COPY --from=build /app/config-demo-app/target/config-demo-app-1.0.0-SNAPSHOT.jar app.jar
EXPOSE 8081

# Último estágio: é o padrão de "docker build ."
FROM runtime-base AS api
COPY --from=build /app/config-service-api/target/spring-config-service-api-1.0.0-SNAPSHOT.jar app.jar
EXPOSE 8080
