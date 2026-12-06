# Stage 1: Build the JAR using Maven
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app

# Copy Maven wrapper and project files
COPY pom.xml .
COPY .mvn .mvn
COPY mvnw .
COPY src ./src

# Package the application
RUN mvn -B clean package -DskipTests

# Stage 2: Run the app in a lightweight image
FROM eclipse-temurin:25-jre-alpine
WORKDIR /app

# Copy JAR from the build stage
COPY --from=build /app/target/*.jar app.jar

# App port
EXPOSE 8080

# Start the application
ENTRYPOINT ["java", "-jar", "app.jar"]
