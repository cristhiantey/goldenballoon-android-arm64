FROM node:22-alpine
ENV NODE_ENV=production PORT=8080
WORKDIR /app
# Render and `docker build -f server/p2p-signaling/Dockerfile .` use the repo root as context.
COPY server/p2p-signaling/package.json ./package.json
COPY server/p2p-signaling/server.js ./server.js
EXPOSE 8080
USER node
CMD ["node","server.js"]
