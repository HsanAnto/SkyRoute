# Build stage: production build of the Angular app. Tests and lint run in CI, not in the image build.
FROM node:26.15.1-alpine3.24 AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npx ng build --configuration production

# Runtime stage: pinned nginx stable, non-root (user nginx, uid 101), listening on 8080.
FROM nginx:1.30.9-alpine
COPY docker/nginx.conf /etc/nginx/nginx.conf
COPY docker/docker-entrypoint.sh /usr/local/bin/skyroute-entrypoint.sh
COPY --from=build /app/dist/skyroute-frontend/browser /usr/share/nginx/html
# config.json is written at container start into /tmp from environment variables (see docker-entrypoint.sh).
RUN chmod 0755 /usr/local/bin/skyroute-entrypoint.sh \
    && rm -f /usr/share/nginx/html/config.json /etc/nginx/conf.d/default.conf
USER nginx
EXPOSE 8080
ENTRYPOINT ["/usr/local/bin/skyroute-entrypoint.sh"]
CMD ["nginx", "-g", "daemon off;"]
