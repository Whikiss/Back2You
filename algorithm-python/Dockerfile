ARG REGISTRY=docker.io
FROM ${REGISTRY}/library/python:3.11-slim
WORKDIR /app
COPY requirements-lock.txt .
ARG PIP_INDEX_URL=https://pypi.org/simple
RUN pip install --no-cache-dir --index-url "${PIP_INDEX_URL}" -r requirements-lock.txt
ARG EMBEDDING_MODEL=BAAI/bge-small-zh-v1.5
ARG HF_ENDPOINT=https://huggingface.co
ENV MATCHING_SEMANTIC_MODEL=${EMBEDDING_MODEL} \
    MATCHING_MODEL_DIR=/opt/models \
    HF_ENDPOINT=${HF_ENDPOINT} \
    HF_HUB_DISABLE_XET=1 \
    HF_HUB_DISABLE_SYMLINKS_WARNING=1
RUN python -c "from fastembed import TextEmbedding; TextEmbedding(model_name='${EMBEDDING_MODEL}', cache_dir='/opt/models')"
COPY app app
RUN useradd --create-home back2you \
    && chown -R back2you:back2you /opt/models
USER back2you
EXPOSE 8001
HEALTHCHECK --interval=30s --timeout=30s --start-period=600s --retries=10 CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8001/internal/v1/health',timeout=15)" || exit 1
CMD ["python","-m","uvicorn","app.main:app","--host","0.0.0.0","--port","8001"]

