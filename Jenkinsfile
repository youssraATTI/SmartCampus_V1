pipeline {
  agent any
  options { skipDefaultCheckout(true); disableConcurrentBuilds() }
  parameters {
    booleanParam(name: 'MINIKUBE', defaultValue: false, description: 'Déployer sur le profil minikube local')
    booleanParam(name: 'VAULT_DEMO', defaultValue: false, description: 'TP7 local uniquement : générer un coffre de démonstration indépendant')
    booleanParam(name: 'TP7', defaultValue: false, description: 'Terraform et Ansible (Linux ou Windows avec Ubuntu WSL)')
  }
  stages {
    stage('Checkout') { steps { checkout scm } }
    stage('Tests et JAR complet') {
      steps {
        script {
          if (isUnix()) { sh 'mvn -B clean verify' }
          else { bat 'mvn -B clean verify' }
        }
        archiveArtifacts artifacts: 'target/*.jar', fingerprint: true
      }
      post { always { junit allowEmptyResults: true, testResults: 'target/*-reports/TEST-*.xml' } }
    }
    stage('Image Docker') {
      steps {
        script {
          if (isUnix()) { sh 'docker build -t smartcampus:integration .' }
          else { bat 'docker build -t smartcampus:integration .' }
        }
      }
    }
    stage('Minikube') {
      when { expression { params.MINIKUBE } }
      steps {
        script {
          if (isUnix()) { sh 'bash ops/minikube.sh' }
          else { bat '"C:/Program Files/Git/bin/bash.exe" --noprofile --norc ops/minikube.sh' }
        }
      }
    }
    stage('Infrastructure Terraform') {
      when { expression { params.TP7 } }
      steps {
        withCredentials([sshUserPrivateKey(credentialsId: 'smartcampus-ssh', keyFileVariable: 'SC_KEY')]) {
          script {
            if (isUnix()) { sh 'bash ops/provision.sh' }
            else { bat '"C:/Program Files/Git/bin/bash.exe" --noprofile --norc ops/provision.sh' }
          }
        }
      }
    }
    stage('Configuration Ansible') {
      when { expression { params.TP7 } }
      steps {
        script {
          def bindings = [sshUserPrivateKey(credentialsId: 'smartcampus-ssh', keyFileVariable: 'ANSIBLE_PRIVATE_KEY_FILE')]
          if (!params.VAULT_DEMO) {
            bindings.add(file(credentialsId: 'vault-pass', variable: 'ANSIBLE_VAULT_PASSWORD_FILE'))
          }
          withCredentials(bindings) {
            if (isUnix()) { sh 'bash ops/configure.sh' }
            else {
              bat '''
                @echo off
                set "WSLENV=VAULT_DEMO:ANSIBLE_PRIVATE_KEY_FILE/p:ANSIBLE_VAULT_PASSWORD_FILE/p:%WSLENV%"
                wsl.exe -d Ubuntu -- bash ops/configure.sh
              '''
            }
          }
        }
      }
    }
  }
}
