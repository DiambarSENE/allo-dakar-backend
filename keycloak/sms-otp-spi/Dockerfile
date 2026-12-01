# Image Keycloak 26.0 avec l'extension « vérification du téléphone par SMS » (compilée dans l'image).
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /spi
COPY pom.xml .
COPY src ./src
RUN mvn -B -ntp package -DskipTests

FROM quay.io/keycloak/keycloak:26.0
COPY --from=build /spi/target/keycloak-sms-otp.jar /opt/keycloak/providers/
# En production (« start »), les extensions sont intégrées par la commande build ; en « start-dev » elle est facultative.
RUN /opt/keycloak/bin/kc.sh build
