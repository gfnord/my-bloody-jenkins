ARG FROM_TAG=2.580.2-jdk21

FROM jenkins/jenkins:${FROM_TAG}

ARG GOSU_VERSION=1.17

# Replace the base image's JDK with Amazon Corretto. 21.0.13.1.2 fixes CVE-2026-114938
# (Java4Shell, Base64 intrinsic heap overflow on AVX-512 CPUs). Version and SHA-256 values
# come from the Corretto GitHub release page; bump all three together.
ARG CORRETTO_VERSION=21.0.13.1.2
ARG CORRETTO_SHA256_LINUX=2aaa2a9a43143b20ff0b28c8d0da27407b97dc40b160d9a2f60a26965815e948
ARG CORRETTO_SHA256_ALPINE=a671ae063e57662ca230c4f8b17456ad13bf1e8593bd95e6ab80c74d5b8c1aa7
USER root
RUN set -e; \
    if [ -f /etc/alpine-release ]; then \
        flavor=alpine-linux-x64; sha256=${CORRETTO_SHA256_ALPINE}; \
    else \
        flavor=linux-x64; sha256=${CORRETTO_SHA256_LINUX}; \
    fi; \
    curl -sSfL -o /tmp/corretto.tar.gz \
        https://corretto.aws/downloads/resources/${CORRETTO_VERSION}/amazon-corretto-${CORRETTO_VERSION}-${flavor}.tar.gz; \
    echo "${sha256}  /tmp/corretto.tar.gz" | sha256sum -c -; \
    rm -rf "${JAVA_HOME}"; \
    mkdir -p "${JAVA_HOME}"; \
    tar -xzf /tmp/corretto.tar.gz -C "${JAVA_HOME}" --strip-components=1; \
    rm /tmp/corretto.tar.gz; \
    java -version 2>&1 | grep -q "Corretto-${CORRETTO_VERSION}"
USER jenkins

# Install plugins
COPY plugins.txt /usr/share/jenkins/ref/

## Issue with jenkins update site and letsencrypt cert. Using -k for the time being
ARG CURL_OPTIONS=-sSfLk
RUN jenkins-plugin-cli -f /usr/share/jenkins/ref/plugins.txt

# Using root to install and run entrypoint.
# We will change the user to jenkins using gosu
USER root

RUN \
     # alpine - Install pip and shadow for usermod
     if [ -f /etc/alpine-release ] ; then \
          apk add --no-cache shadow python3 py3-setuptools py3-pip \
          ; \
     # debian - Install pip
     elif [ -f /etc/debian_version ] ; then \
          apt-get update -y && \
          apt-get install -y --no-install-recommends python3 python3-setuptools python3-pip && \
          rm -rf /var/lib/apt/lists/* \
          ; \
     fi

RUN  pip3 install --break-system-packages --no-cache-dir wheel \
  && pip3 install --break-system-packages --no-cache-dir PyYAML six requests

RUN curl $CURL_OPTIONS https://releases.hashicorp.com/envconsul/0.13.2/envconsul_0.13.2_linux_amd64.zip -o /tmp/envconsul.zip && \
    unzip -d /usr/bin /tmp/envconsul.zip && \
    chmod +x /usr/bin/envconsul && \
    rm /tmp/envconsul.zip

RUN curl $CURL_OPTIONS -o /usr/bin/gosu https://github.com/tianon/gosu/releases/download/${GOSU_VERSION}/gosu-amd64 && \
     chmod +x /usr/bin/gosu

# Separate between JENKINS_HOME and WORKSPACE dir. Best if we use NFS for JENKINS_HOME
RUN mkdir -p /jenkins-workspace-home && \
    chown -R jenkins:jenkins /jenkins-workspace-home

# Do things on behalf of jenkins user
USER jenkins

# Add all init groovy scripts to ref folder and change their ext to .override
# so Jenkins will override them every time it starts
COPY init-scripts/* /usr/share/jenkins/ref/init.groovy.d/

RUN cd /usr/share/jenkins/ref/init.groovy.d/ && \
    for f in *.groovy; do mv "$f" "${f}.override"; done

# Add configuration handlers groovy scripts
COPY config-handlers /usr/share/jenkins/config-handlers

VOLUME /jenkins-workspace-home

# Revert to root
USER root

COPY bin/* /usr/bin/

ENV CONFIG_FILE_LOCATION=/dev/shm/jenkins-config.yml
ENV TOKEN_FILE_LOCATION=/dev/shm/.api-token
ENV CONFIG_CACHE_DIR=/dev/shm/.jenkins-config-cache
ENV QUIET_STARTUP_FILE_LOCATION=/dev/shm/quiet-startup-mutex

####################################################################################
# GENERAL Configuration variables
####################################################################################
# Let the master be a master, don't run any jobs on it
ENV JENKINS_ENV_EXECUTERS=0
# If true, then workspaceDir will changed its defaults from ${JENKINS_HOME}/workspace
# to /jenkins-workspace-home/workspace/${ITEM_FULLNAME}
# This is useful in case your JENKINS_HOME is mapped to NFS mount,
# slowing down the workspace
ENV JENKINS_ENV_CHANGE_WORKSPACE_DIR=true
####################################################################################
# ADDITIONAL JAVA_OPTS
####################################################################################
# Each JAVA_OPTS_* variable will be added to the JAVA_OPTS variable before startup
#
# Don't run the setup wizard
ENV JAVA_OPTS_DISABLE_WIZARD="-Djenkins.install.runSetupWizard=false"
# See https://wiki.jenkins.io/display/JENKINS/Configuring+Content+Security+Policy
ENV JAVA_OPTS_CSP="-Dhudson.model.DirectoryBrowserSupport.CSP=\"sandbox allow-same-origin allow-scripts; default-src 'self'; script-src * 'unsafe-eval'; img-src *; style-src * 'unsafe-inline'; font-src *\""
# See https://issues.jenkins-ci.org/browse/JENKINS-24752
ENV JAVA_OPTS_LOAD_STATS_CLOCK="-Dhudson.model.LoadStatistics.clock=1000"
####################################################################################

####################################################################################
# JNLP Tunnel Variables
####################################################################################
# Default port for http
ENV JENKINS_HTTP_PORT_FOR_SLAVES=8080
# This is used by docker slaves to get the actual jenkins URL
# in case jenkins is behind a load-balancer or a reverse proxy
#
# JENKINS_IP_FOR_SLAVES will be evaluated in the following order:
#    $JENKINS_ENV_HOST_IP ||
#    $(eval $JENKINS_ENV_HOST_IP_CMD) ||
#    ''
#ENV JENKINS_ENV_HOST_IP=<REAL_IP>
#ENV JENKINS_ENV_HOST_IP_CMD='<command to fetch ip>'
# This variable will be evaluated and should retrun a valid IP address:
# General:  JENKINS_ENV_HOST_IP_CMD='ip route | grep default | awk '"'"'{print $3}'"'"''
####################################################################################

# If sshd enabled, this will be the port
EXPOSE 16022
ENTRYPOINT ["tini", "--", "/usr/bin/entrypoint.sh"]
