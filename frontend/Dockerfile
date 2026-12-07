FROM node:24-alpine AS build
WORKDIR /build
COPY package*.json .
RUN npm ci
COPY . .
RUN npm run build
FROM nginx:stable-alpine
COPY nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY nginx/15-retriova.envsh /docker-entrypoint.d/15-retriova.envsh
COPY --from=build /build/dist /usr/share/nginx/html
