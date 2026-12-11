# The image the server builds itself from what scripts/publish-dist.sh put in the branch "dist" (as moneyflow and
# babydetails do): nothing is compiled here, the unpacked boot jar (server/app) only goes onto a JRE. Context:
# deploy/data/dist/server. The Dockerfile at the root builds the same image from the sources, for local use.
FROM eclipse-temurin:25-jre-alpine
ENV LANG=C.UTF-8 LC_ALL=C.UTF-8 NYAM_MAX_HEAP=256m
RUN addgroup -g 1000 nyam && adduser -u 1000 -G nyam -H -D -s /sbin/nologin nyam
COPY app /app
USER 1000:1000
EXPOSE 8080
ENTRYPOINT ["/bin/sh", "-c", "exec java -Xmx\"$NYAM_MAX_HEAP\" -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError -jar /app/nyam.jar \"$@\"", "nyam"]
