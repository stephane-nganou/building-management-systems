FROM node:26.15.0-alpine@sha256:86e5f875d14818ce8131f24a3e8936c20694140045b8f03b645e60534852424e AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# The API version is baked into the bundle, so it is a build argument rather
# than a runtime variable, and it has to match the backend's BMS_API_VERSION,
# or the app calls a path that is not served. See src/app/core/api.ts.
ARG API_VERSION=v1
RUN npm run build

FROM nginx:1.30.9-alpine@sha256:f4d899d80aace5e118306956588eb256be0a1bcac97058d98e4788cd1c9082d5
# nginx substitutes the environment into anything under templates/ at startup.
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
ENV BACKEND_ORIGIN=http://backend:8080
COPY --from=build /build/dist/frontend/browser /usr/share/nginx/html
EXPOSE 80
