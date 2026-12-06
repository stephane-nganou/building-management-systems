FROM node:24.23.0-alpine@sha256:c20202e30389495313c0525dea9595a486ff2b09dda6bdf40bf95706e2498a54 AS build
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
