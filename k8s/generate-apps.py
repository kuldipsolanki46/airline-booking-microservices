import json

NAMESPACE = "aero"

JAVA_OPTIONS = (
    "-Xms64m -Xmx224m "
    "-XX:ActiveProcessorCount=2 -Xss512k"
)

CONFIG_URL = "http://config-server:8888"
EUREKA_URL = "http://discovery-server:8761/eureka/"
JWKS_URL = "http://auth-service:8081/.well-known/jwks.json"

resources = []


def env_value(name, value):
    return {
        "name": name,
        "value": str(value)
    }


def env_secret(name):
    return {
        "name": name,
        "valueFrom": {
            "secretKeyRef": {
                "name": "aero-credentials",
                "key": name
            }
        }
    }


def env_field(name, field):
    return {
        "name": name,
        "valueFrom": {
            "fieldRef": {
                "fieldPath": field
            }
        }
    }


def database(prefix, db_name, username):
    return {
        f"{prefix}_DB_URL":
            f"jdbc:postgresql://postgres:5432/{db_name}",
        f"{prefix}_DB_USERNAME": username
    }


def application(name, port, settings,
                secrets=None,
                discovery=False,
                rsa_keys=False):

    variables = [
        env_value("JAVA_TOOL_OPTIONS", JAVA_OPTIONS),
        env_value("MANAGEMENT_ENDPOINT_HEALTH_PROBES_ENABLED", "true")
    ]

    for key, value in settings.items():
        variables.append(env_value(key, value))

    for secret in secrets or []:
        variables.append(env_secret(secret))

    if discovery:
        variables.extend([
            env_value("EUREKA_URL", EUREKA_URL),
            env_field("SERVICE_HOST", "status.podIP"),
            env_field("EUREKA_INSTANCE_INSTANCE_ID", "metadata.name")
        ])

    container = {
        "name": name,
        "image": f"aero-microservices-{name}:latest",
        "imagePullPolicy": "Never",
        "ports": [
            {"containerPort": port}
        ],
        "env": variables,
        "resources": {
            "requests": {
                "memory": "256Mi",
                "cpu": "100m"
            },
            "limits": {
                "memory": "640Mi",
                "cpu": "1"
            }
        },
        "startupProbe": {
            "httpGet": {
                "path": "/actuator/health/liveness",
                "port": port
            },
            "periodSeconds": 5,
            "failureThreshold": 40
        },
        "readinessProbe": {
            "httpGet": {
                "path": "/actuator/health/readiness",
                "port": port
            },
            "periodSeconds": 10
        },
        "livenessProbe": {
            "httpGet": {
                "path": "/actuator/health/liveness",
                "port": port
            },
            "periodSeconds": 15
        }
    }

    pod_spec = {
        "containers": [container]
    }

    if rsa_keys:
        pod_spec["securityContext"] = {
            "runAsUser": 10001,
            "runAsGroup": 10001,
            "fsGroup": 10001
        }

        pod_spec["volumes"] = [
            {
                "name": "rsa-keys",
                "secret": {
                    "secretName": "auth-rsa-keys",
                    "defaultMode": 288
                }
            }
        ]

        container["volumeMounts"] = [
            {
                "name": "rsa-keys",
                "mountPath": "/run/keys",
                "readOnly": True
            }
        ]

    resources.append({
        "apiVersion": "apps/v1",
        "kind": "Deployment",
        "metadata": {
            "name": name,
            "namespace": NAMESPACE
        },
        "spec": {
            "replicas": 1,
            "selector": {
                "matchLabels": {"app": name}
            },
            "template": {
                "metadata": {
                    "labels": {"app": name}
                },
                "spec": pod_spec
            }
        }
    })

    resources.append({
        "apiVersion": "v1",
        "kind": "Service",
        "metadata": {
            "name": name,
            "namespace": NAMESPACE
        },
        "spec": {
            "type": "ClusterIP",
            "selector": {
                "app": name
            },
            "ports": [
                {
                    "port": port,
                    "targetPort": port
                }
            ]
        }
    })


# ==========================
# Discovery Server
# ==========================

application(
    "discovery-server",
    8761,
    {
        "DISCOVERY_PORT": "8761",
        "DISCOVERY_BIND_ADDRESS": "0.0.0.0"
    }
)


# ==========================
# Auth Service
# ==========================

application(
    "auth-service",
    8081,
    {
        "AUTH_PORT": "8081",
        "SERVER_ADDRESS": "0.0.0.0",
        "CONFIG_SERVER_URL": CONFIG_URL,

        **database("AUTH", "auth_db", "auth_user"),

        "AUTH_PRIVATE_KEY": "file:/run/keys/private.pem",
        "AUTH_PUBLIC_KEY": "file:/run/keys/public.pem"
    },
    secrets=["AUTH_DB_PASSWORD"],
    discovery=True,
    rsa_keys=True
)


# ==========================
# Flight Service
# ==========================

application(
    "flight-service",
    8082,
    {
        "FLIGHT_PORT": "8082",
        "FLIGHT_BIND_ADDRESS": "0.0.0.0",
        "CONFIG_SERVER_URL": CONFIG_URL,

        **database("FLIGHT", "flight_db", "flight_user"),

        "AUTH_JWKS_URI": JWKS_URL,
        "REDIS_HOST": "redis",
        "REDIS_PORT": "6379"
    },
    secrets=[
        "FLIGHT_DB_PASSWORD",
        "INTERNAL_BOOKING_PASSWORD"
    ],
    discovery=True
)


# ==========================
# Booking Service
# ==========================

application(
    "booking-service",
    8083,
    {
        "BOOKING_PORT": "8083",
        "BOOKING_BIND_ADDRESS": "0.0.0.0",
        "CONFIG_SERVER_URL": CONFIG_URL,

        **database("BOOKING", "booking_db", "booking_user"),

        "AUTH_JWKS_URI": JWKS_URL,
        "KAFKA_BOOTSTRAP_SERVERS": "kafka:9092"
    },
    secrets=[
        "BOOKING_DB_PASSWORD",
        "INTERNAL_BOOKING_PASSWORD"
    ],
    discovery=True
)


# ==========================
# Notification Service
# ==========================

application(
    "notification-service",
    8084,
    {
        "NOTIFICATION_PORT": "8084",
        "NOTIFICATION_BIND_ADDRESS": "0.0.0.0",
        "CONFIG_SERVER_URL": CONFIG_URL,

        **database(
            "NOTIFICATION",
            "notification_db",
            "notification_user"
        ),

        "KAFKA_BOOTSTRAP_SERVERS": "kafka:9092"
    },
    secrets=["NOTIFICATION_DB_PASSWORD"]
)


# ==========================
# API Gateway
# ==========================

application(
    "api-gateway",
    8080,
    {
        "GATEWAY_PORT": "8080",
        "GATEWAY_BIND_ADDRESS": "0.0.0.0",
        "CONFIG_SERVER_URL": CONFIG_URL,
        "EUREKA_URL": EUREKA_URL
    }
)


print(json.dumps({
    "apiVersion": "v1",
    "kind": "List",
    "items": resources
}, indent=2))