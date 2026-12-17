FROM node:26.13.1-bookworm-slim
WORKDIR /app
ENV NEXT_TELEMETRY_DISABLED=1 API_ORIGIN=http://api:8080
COPY package*.json ./
RUN npm ci --ignore-scripts
COPY . .
RUN npm run build
USER node
CMD ["npm","start"]
