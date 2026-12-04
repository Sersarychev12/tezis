FROM python:3.10-slim

ENV PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    SILERO_MODEL=/models/v5_ru.pt

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends libgomp1 \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN pip install --index-url https://download.pytorch.org/whl/cpu \
        --extra-index-url https://pypi.org/simple \
        --timeout 60 \
        torch==2.9.1 \
    && pip install --timeout 60 -r requirements.txt

COPY server.py .

EXPOSE 3002
CMD ["python", "server.py"]
