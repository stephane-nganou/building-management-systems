FROM node:26.14.0-alpine@sha256:454d0b047f8c94058fee4e5c4c05c6ff84eb61989321c334cbb6f343f295a9eb AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# The API version is baked into the bundle, so it is a build argument rather
# than a runtime variable, and it has to match the backend's BMS_API_VERSION,
# or the app calls a path that is not served. See src/app/core/api.ts.
ARG API_VERSION=v1
RUN npm run build

FROM nginx:1.30.8-alpine@sha256:8eb04fe3b385090e9aa02961f77398ad09b6bf33ab07f6669a5bb7acce22c0d3
# nginx substitutes the environment into anything under templates/ at startup.
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
ENV BACKEND_ORIGIN=http://backend:8080
COPY --from=build /build/dist/frontend/browser /usr/share/nginx/html
EXPOSE 80
