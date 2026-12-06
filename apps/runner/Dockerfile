FROM python:3.13-slim
WORKDIR /service
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY worker.py sandbox.py ./
# Control plane only; deploy on the dedicated execution host's private network.
# Never mount its Docker socket or service credentials into candidate images.
CMD ["uvicorn","worker:app","--host","0.0.0.0","--port","8081","--workers","1","--limit-concurrency","8"]
