# --- Etapa 1: build com Maven ---
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Baixa as dependências primeiro para aproveitar o cache de camadas
COPY pom.xml .
RUN mvn -B dependency:go-offline -DskipTests || true

COPY src ./src
RUN mvn -B package -DskipTests

# --- Etapa 2: imagem final só com o JRE ---
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Não roda como root
RUN addgroup -S app && adduser -S app -G app
USER app

COPY --from=build /app/target/payments-api-1.0.0.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
