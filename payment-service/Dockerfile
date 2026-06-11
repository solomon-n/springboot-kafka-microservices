FROM eclipse-temurin:17-jre

WORKDIR /app

RUN mkdir -p /app/newrelic

ADD https://download.newrelic.com/newrelic/java-agent/newrelic-agent/current/newrelic.jar /app/newrelic/newrelic.jar

COPY target/payment-service.jar payment-service.jar

EXPOSE 8085

ENV JAVA_TOOL_OPTIONS="-javaagent:/app/newrelic/newrelic.jar"

ENTRYPOINT ["java", "-jar", "payment-service.jar"]
