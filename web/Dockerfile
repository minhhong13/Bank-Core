FROM node:22-alpine AS build

WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY . .

# Vite embeds VITE_* values in the public client bundle. Keep this image in Mock mode.
ENV VITE_DATA_SOURCE=mock
RUN npm run build

FROM nginxinc/nginx-unprivileged:alpine AS web

COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/ /usr/share/nginx/html/

EXPOSE 8080
