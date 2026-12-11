# All You Can Eat Buddy: one image with the Spring Boot server and the built React app inside (as pslink).
# Port 8080, health at GET /actuator/health/readiness, NYAM_MAX_HEAP caps the Java heap.

# ---- web ---------------------------------------------------------------------------------
FROM node:24-alpine AS web
WORKDIR /src/web
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web/ ./
RUN npm run build

# ---- server: the boot jar, unpacked -------------------------------------------------------
FROM eclipse-temurin:25-jdk-alpine AS server
WORKDIR /src/server
COPY server/gradlew server/settings.gradle.kts server/build.gradle.kts ./
COPY server/gradle ./gradle
RUN ./gradlew dependencies --no-daemon -q > /dev/null || true
COPY server/src ./src
COPY --from=web /src/web/dist /src/web/dist
ARG NYAM_VERSION=0.1.0
RUN ./gradlew bootJar -PwithWeb -x webBuild --no-daemon -q -Pnyam.version=$NYAM_VERSION \
    && cp build/libs/nyam-server-*.jar /tmp/nyam.jar \
    && java -Djarmode=tools -jar /tmp/nyam.jar extract --destination /out/app

# ---- runtime -------------------------------------------------------------------------------
FROM eclipse-temurin:25-jre-alpine
ENV LANG=C.UTF-8 LC_ALL=C.UTF-8 NYAM_MAX_HEAP=256m
RUN addgroup -g 1000 nyam && adduser -u 1000 -G nyam -H -D -s /sbin/nologin nyam
COPY --from=server /out/app /app
USER 1000:1000
EXPOSE 8080
ENTRYPOINT ["/bin/sh", "-c", "exec java -Xmx\"$NYAM_MAX_HEAP\" -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError -jar /app/nyam.jar \"$@\"", "nyam"]
