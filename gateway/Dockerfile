FROM nginxinc/nginx-unprivileged:1.29-alpine

COPY gateway/nginx.conf      /etc/nginx/conf.d/default.conf
COPY gateway/seguranca.conf  /etc/nginx/snippets/seguranca.conf
COPY gateway/cors.conf       /etc/nginx/snippets/cors.conf
COPY gateway/proxy.conf      /etc/nginx/snippets/proxy.conf
COPY frontend/               /usr/share/nginx/html/
EXPOSE 8080
