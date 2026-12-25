# syntax=docker/dockerfile:1.7
# OA 后端镜像（Task10.1）：多阶段构建，运行时仅保留 JRE 25 + 可执行 JAR。
# 版本与本地基线对齐：Temurin 25.0.5.1+2（Ubuntu Noble）。
ARG JDK_IMAGE=eclipse-temurin:25.0.5.1_2-jdk-noble
ARG JRE_IMAGE=eclipse-temurin:25.0.5.1_2-jre-noble

FROM ${JDK_IMAGE} AS build
WORKDIR /workspace

# 复制整个后端源码（.dockerignore 已排除各模块 target 与日志），用项目自带 Maven Wrapper 构建。
COPY . .
RUN sed -i 's/\r$//' mvnw \
    && sh ./mvnw -B -ntp -DskipTests package

FROM ${JRE_IMAGE} AS runtime
ENV LANG=C.UTF-8 \
    TZ=Asia/Shanghai \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -Duser.timezone=Asia/Shanghai"
WORKDIR /app

# 非 root 运行；运行镜像自带 bash，供 compose healthcheck 访问 /api/v1/health。
RUN groupadd --system oa \
    && useradd --system --gid oa --home-dir /app --shell /usr/sbin/nologin oa

COPY --from=build --chown=oa:oa /workspace/oa-boot/target/oa-boot-0.1.0-SNAPSHOT.jar /app/app.jar

USER oa
EXPOSE 8080

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]