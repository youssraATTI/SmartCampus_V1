FROM ubuntu:24.04
RUN sed -i 's/^Components: .*/Components: main/' /etc/apt/sources.list.d/ubuntu.sources \
 && apt-get -o Acquire::Retries=5 update \
 && apt-get install -y --no-install-recommends openssh-server python3 python3-apt sudo \
 && rm -rf /var/lib/apt/lists/* \
 && mkdir -p /run/sshd \
 && useradd -m -s /bin/bash deploy \
 && usermod -p '*' deploy \
 && echo "deploy ALL=(ALL) NOPASSWD:ALL" > /etc/sudoers.d/deploy \
 && chmod 440 /etc/sudoers.d/deploy
COPY cle.pub /home/deploy/.ssh/authorized_keys
RUN chown -R deploy:deploy /home/deploy/.ssh \
 && chmod 700 /home/deploy/.ssh \
 && chmod 600 /home/deploy/.ssh/authorized_keys
EXPOSE 22 80
RUN rm -f /etc/ssh/ssh_host_*
CMD ["sh", "-c", "ssh-keygen -A && exec /usr/sbin/sshd -D -e"]

