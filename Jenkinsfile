pipeline {
    agent any

    parameters {
        choice(
            name: 'ENVIRONMENT',
            choices: ['dev', 'test'],
            description: 'Выберите окружение для запуска (dev или test)'
        )
        string(
            name: 'DEPLOY_DIR',
            defaultValue: '/projects/lab08_deploy',
            trim: true,
            description: 'Каталог развертывания внутри контейнера Jenkins'
        )
    }

    environment {
        SOURCE_JAR = 'target/lab08-1.0-SNAPSHOT.jar'
        DEFAULT_DEPLOY_DIR = '/projects/lab08_deploy'
    }

    stages {
        stage('Validate Environment') {
            steps {
                script {
                    def targetEnv = params.ENVIRONMENT ?: 'dev'
                    if (!(targetEnv in ['dev', 'test'])) {
                        error("Неподдерживаемое окружение: ${targetEnv}")
                    }
                    def configPath = "config/${targetEnv}.properties"
                    if (!fileExists(configPath)) {
                        error("Файл конфигурации не найден: ${configPath}")
                    }
                    def deployDir = (params.DEPLOY_DIR ?: env.DEFAULT_DEPLOY_DIR).trim().replaceAll('/+$', '')
                    if (!deployDir) {
                        error('Параметр DEPLOY_DIR не может быть пустым')
                    }
                    echo "Выбрано окружение: ${targetEnv} (конфигурация: ${configPath})"
                    echo "Каталог развертывания: ${deployDir}"
                }
            }
        }

        stage('Build') {
            steps {
                sh 'mvn compile'
            }
        }

        stage('Static Analysis') {
            steps {
                sh 'mvn checkstyle:check'
            }
        }

        stage('Test') {
            steps {
                sh 'mvn test'
            }
        }

        stage('Package') {
            steps {
                sh 'mvn clean package -DskipTests'
            }
        }

        stage('Deploy') {
            steps {
                script {
                    def deployDir = (params.DEPLOY_DIR ?: env.DEFAULT_DEPLOY_DIR).trim().replaceAll('/+$', '')
                    if (!deployDir) {
                        error('Параметр DEPLOY_DIR не может быть пустым')
                    }
                    withEnv([
                        "DEPLOY_DIR=${deployDir}",
                        "DEPLOY_JAR=${deployDir}/application.jar",
                        "BACKUP_JAR=${deployDir}/backup/previous-application.jar"
                    ]) {
                        sh '''
                            set -e

                            if [ ! -f "$SOURCE_JAR" ]; then
                                echo "ОШИБКА: Исполняемый JAR не найден: $SOURCE_JAR"
                                exit 1
                            fi

                            if [ ! -f "config/dev.properties" ] || [ ! -f "config/test.properties" ]; then
                                echo "ОШИБКА: Отсутствуют конфигурационные файлы в каталоге config/"
                                exit 1
                            fi

                            mkdir -p "$DEPLOY_DIR" "$DEPLOY_DIR/config" "$DEPLOY_DIR/backup" "$DEPLOY_DIR/logs"
                            if [ ! -w "$DEPLOY_DIR" ]; then
                                echo "ОШИБКА: Нет прав на запись в каталог развертывания: $DEPLOY_DIR"
                                exit 1
                            fi

                            if [ -f "$DEPLOY_JAR" ]; then
                                echo "Сохранение предыдущей версии JAR в резервную копию: $BACKUP_JAR"
                                cp -f "$DEPLOY_JAR" "$BACKUP_JAR"
                                sha256sum "$BACKUP_JAR"
                            else
                                echo "Предыдущая версия JAR отсутствует (первое развертывание)."
                            fi

                            echo "Копирование нового JAR: $SOURCE_JAR -> $DEPLOY_JAR"
                            cp -f "$SOURCE_JAR" "$DEPLOY_JAR"

                            echo "Копирование конфигурационных файлов в $DEPLOY_DIR/config/"
                            cp -f "config/dev.properties" "$DEPLOY_DIR/config/dev.properties"
                            cp -f "config/test.properties" "$DEPLOY_DIR/config/test.properties"

                            if [ ! -f "$DEPLOY_JAR" ] || [ ! -f "$DEPLOY_DIR/config/dev.properties" ] || [ ! -f "$DEPLOY_DIR/config/test.properties" ]; then
                                echo "ОШИБКА: Проверка развернутых файлов не пройдена"
                                exit 1
                            fi

                            echo "Развернутые файлы:"
                            ls -la "$DEPLOY_DIR" "$DEPLOY_DIR/config" "$DEPLOY_DIR/backup"
                            sha256sum "$DEPLOY_JAR"
                        '''
                    }
                }
            }
        }

        stage('Run and Verify') {
            steps {
                withCredentials([string(credentialsId: 'food-delivery-admin-secret', variable: 'ADMIN_PROMO_SECRET')]) {
                    script {
                        def targetEnv = params.ENVIRONMENT ?: 'dev'
                        def deployDir = (params.DEPLOY_DIR ?: env.DEFAULT_DEPLOY_DIR).trim().replaceAll('/+$', '')
                        if (!deployDir) {
                            error('Параметр DEPLOY_DIR не может быть пустым')
                        }
                        withEnv([
                            "TARGET_ENV=${targetEnv}",
                            "DEPLOY_DIR=${deployDir}",
                            "DEPLOY_JAR=${deployDir}/application.jar",
                            "BACKUP_JAR=${deployDir}/backup/previous-application.jar"
                        ]) {
                            try {
                                sh '''
                                    set -e

                                    CONFIG_FILE="${DEPLOY_DIR}/config/${TARGET_ENV}.properties"
                                    SMOKE_OUT="${DEPLOY_DIR}/logs/last-smoke-run.out"

                                    if [ ! -f "$DEPLOY_JAR" ]; then
                                        echo "ОШИБКА: Развернутый JAR не найден: $DEPLOY_JAR"
                                        exit 1
                                    fi
                                    if [ ! -f "$CONFIG_FILE" ]; then
                                        echo "ОШИБКА: Файл конфигурации не найден: $CONFIG_FILE"
                                        exit 1
                                    fi

                                    echo "Запуск развернутого JAR с окружением: $TARGET_ENV ($CONFIG_FILE)"
                                    if ! java -Dapp.config="$CONFIG_FILE" \
                                              -Dsmoke.expected.env="$TARGET_ENV" \
                                              -Dapp.log.file="${DEPLOY_DIR}/logs/application.log" \
                                              -jar "$DEPLOY_JAR" > "$SMOKE_OUT" 2>&1; then
                                        cat "$SMOKE_OUT"
                                        echo "ОШИБКА: Приложение завершилось с ненулевым кодом возврата"
                                        exit 1
                                    fi

                                    cat "$SMOKE_OUT"
                                    grep -q "env=${TARGET_ENV}" "$SMOKE_OUT"
                                    grep -q "SMOKE TEST PASSED" "$SMOKE_OUT"
                                    echo "Проверка Run and Verify для окружения ${TARGET_ENV} успешно завершена."
                                '''
                            } catch (Exception e) {
                                echo "Ошибка на этапе Run and Verify: ${e.message}"
                                sh '''
                                    if [ -f "$BACKUP_JAR" ]; then
                                        echo "Выполняется откат (Rollback): восстановление $BACKUP_JAR -> $DEPLOY_JAR"
                                        cp -f "$BACKUP_JAR" "$DEPLOY_JAR"
                                        sha256sum "$DEPLOY_JAR"
                                        echo "Предыдущая версия JAR успешно восстановлена."
                                    else
                                        echo "Откат невозможен: резервная копия $BACKUP_JAR отсутствует."
                                    fi
                                '''
                                throw e
                            }
                        }
                    }
                }
            }
        }
    }
}
