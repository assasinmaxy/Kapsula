FROM python:3.12-slim

WORKDIR /app

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY app ./app

RUN groupadd -r kapsula && useradd -r -g kapsula -d /app -s /sbin/nologin kapsula \
    && mkdir -p /data/snapshots \
    && chown -R kapsula:kapsula /data /app

ENV KAPSULA_SNAPSHOTS_DIR=/data/snapshots
ENV KAPSULA_WORKERS=2
VOLUME ["/data"]

USER kapsula

EXPOSE 8080

CMD ["sh", "-c", "uvicorn app.main:app --host 0.0.0.0 --port 8080 --workers ${KAPSULA_WORKERS:-2}"]
