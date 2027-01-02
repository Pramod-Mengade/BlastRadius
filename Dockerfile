FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --chown=10001:10001 target/blastradius.jar app.jar
COPY --chown=10001:10001 demo/projects/ /projects/
COPY --chown=10001:10001 target/demo-repository/ /app/.m2/repository/
USER 10001:10001
ENV SERVER_ADDRESS=0.0.0.0 BLASTRADIUS_PROJECTS_ROOT=/projects
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --start-period=45s --retries=5 CMD wget -Y off -q -O /dev/null http://127.0.0.1:8080/api/v1/scans?size=1 || exit 1
ENTRYPOINT ["java","-Duser.home=/app","-XX:MaxRAMPercentage=70","-jar","app.jar"]
