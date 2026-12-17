# Only the administrator's catalog is used in the networked stage.
FROM node:22-bookworm-slim@sha256:bb1bfa8eeb0ecbb463fc52f1b689d147b73f53cc57ab6cf0d22eb27504e27070 AS base
FROM base AS cache
WORKDIR /catalog
COPY package.json ./
RUN npm install --registry=https://registry.npmjs.org/ --ignore-scripts --legacy-peer-deps \
    --no-audit --no-fund --no-update-notifier --cache=/catalog/cache

FROM base
COPY --from=cache /catalog/cache/_cacache /opt/npm-cache/_cacache
COPY runner.mjs /opt/runner.mjs
USER 1000:1000
WORKDIR /job
ENTRYPOINT ["node", "/opt/runner.mjs"]
