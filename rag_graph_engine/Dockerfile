FROM python:3.12.8-slim
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
RUN useradd --system --uid 10001 engine
WORKDIR /app
# Só PyYAML em runtime; psycopg e pytest ficam de fora (a API usa índice em memória).
RUN pip install --no-cache-dir "pyyaml>=6.0.1"
COPY src ./src
USER 10001
EXPOSE 8000
# domain/ é montado em /app/domain (somente leitura) pelo docker-compose.yml
CMD ["python", "src/api.py", "--features-dir", "/app/domain/features", "--host", "0.0.0.0", "--port", "8000"]
