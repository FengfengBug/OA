# syntax=docker/dockerfile:1.7
# OA 前端镜像（Task10.1）：Node 24 构建静态资源，Nginx 1.29 提供 SPA 与 /api 反向代理。
ARG NODE_IMAGE=node:24.15.0-alpine
ARG NGINX_IMAGE=nginx:1.29.3-alpine

FROM ${NODE_IMAGE} AS build
ARG NPM_REGISTRY=https://registry.npmmirror.com
WORKDIR /app

RUN npm config set registry "${NPM_REGISTRY}" \
    && npm install -g pnpm@9.15.9

COPY package.json pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile --registry="${NPM_REGISTRY}"

COPY . .
RUN pnpm build

FROM ${NGINX_IMAGE} AS runtime
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html

EXPOSE 80