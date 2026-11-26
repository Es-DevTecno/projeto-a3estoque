# 1ª etapa: compila o projeto com Maven
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY . .
RUN ./mvnw -q -B package -DskipTests

# 2ª etapa: imagem final só com o Java e o .jar (menor e mais segura)
FROM eclipse-temurin:21-jre
WORKDIR /app
# não roda como root
RUN useradd -r -u 1001 app
USER app
COPY --from=build /app/target/*.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
