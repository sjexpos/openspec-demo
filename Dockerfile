FROM amazoncorretto:25-alpine-jdk
LABEL AUTHOR='Sergio Exposito'
LABEL EMAIL='sjexpos@gmail.com'

# ENV JAVA_XMS                    <set initial Java heap size>
# ENV JAVA_XMX                    <set maximum Java heap size>
# ENV SERVER_PORT                 <port to run server>
# ENV MANAGEMENT_SERVER_PORT
# ENV SPRING_DATASOURCE_HOST      <postgres server host name>
# ENV SPRING_DATASOURCE_PORT      <postgres server port>
# ENV SPRING_DATASOURCE_DBNAME    <postgres dbname>
# ENV SPRING_DATASOURCE_USERNAME  <postgres username>
# ENV SPRING_DATASOURCE_PASSWORD  <postgres password>

ADD target/openspec-demo*.jar /opt/openspec-demo.jar

RUN echo "#!/bin/sh" > /opt/entrypoint.sh && \
    echo "" >> /opt/entrypoint.sh && \
    echo "echo \"===============================================\" " >> /opt/entrypoint.sh && \
    echo "echo \"JAVA_XMS: \$JAVA_XMS \" " >> /opt/entrypoint.sh && \
    echo "echo \"JAVA_XMX: \$JAVA_XMX \" " >> /opt/entrypoint.sh && \
    echo "echo \"===============================================\" " >> /opt/entrypoint.sh && \
    echo "echo \"SERVER_PORT: \$SERVER_PORT \" " >> /opt/entrypoint.sh && \
    echo "echo \"MANAGEMENT_SERVER_PORT: \$MANAGEMENT_SERVER_PORT \" " >> /opt/entrypoint.sh && \
    echo "echo \"SPRING_DATASOURCE_HOST: \$SPRING_DATASOURCE_HOST \" " >> /opt/entrypoint.sh && \
    echo "echo \"SPRING_DATASOURCE_PORT: \$SPRING_DATASOURCE_PORT \" " >> /opt/entrypoint.sh && \
    echo "echo \"SPRING_DATASOURCE_DBNAME: \$SPRING_DATASOURCE_DBNAME \" " >> /opt/entrypoint.sh && \
    echo "echo \"SPRING_DATASOURCE_USERNAME: \$SPRING_DATASOURCE_USERNAME \" " >> /opt/entrypoint.sh && \
    echo "echo \"SPRING_DATASOURCE_PASSWORD: \$SPRING_DATASOURCE_PASSWORD \" " >> /opt/entrypoint.sh && \
    echo "echo \"===============================================\" " >> /opt/entrypoint.sh && \
    echo "" >> /opt/entrypoint.sh && \
    echo "java \
        -Xms\$JAVA_XMS -Xmx\$JAVA_XMX \
        -Dserver.port=\$SERVER_PORT \
        -Dmanagement.server.port=\$MANAGEMENT_SERVER_PORT \
        -Dspring.datasource.host=\$SPRING_DATASOURCE_HOST \
        -Dspring.datasource.port=\$SPRING_DATASOURCE_PORT \
        -Dspring.datasource.dbname=\$SPRING_DATASOURCE_DBNAME \
        -Dspring.datasource.username=\$SPRING_DATASOURCE_USERNAME \
        -Dspring.datasource.password=\$SPRING_DATASOURCE_PASSWORD \
        -jar /opt/openspec-demo.jar" >> /opt/entrypoint.sh

RUN chmod 755 /opt/entrypoint.sh

EXPOSE ${PORT}

ENTRYPOINT [ "/opt/entrypoint.sh" ]

