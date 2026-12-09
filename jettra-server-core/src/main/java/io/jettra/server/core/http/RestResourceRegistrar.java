package io.jettra.server.core.http;

import io.jettra.server.core.JettraServer;
import io.jettra.server.core.security.entity.JRole;
import io.jettra.server.core.security.entity.JUser;

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Registra automáticamente instancias de recursos REST anotados con {@code @Path}
 * (incluyendo clases generadas en tiempo de compilación por {@code @RestRepository})
 * sobre {@link JettraServer}, respetando sus anotaciones de enrutamiento y seguridad
 * ({@code @Secured}, {@code @RolesAllowed}, {@code @PermitAll}, {@code @DenyAll}).
 */
public final class RestResourceRegistrar {

    private RestResourceRegistrar() {
    }

    private record MethodRoute(
            Method method,
            HttpMethod httpMethod,
            String fullPath,
            boolean hasPathParams,
            boolean permitAll,
            boolean denyAll,
            boolean secured,
            Set<String> rolesAllowed
    ) {
    }

    public static void register(JettraServer server, Object resource) {
        if (server == null || resource == null) {
            throw new IllegalArgumentException("JettraServer y el recurso REST no pueden ser nulos");
        }
        Class<?> clazz = resource.getClass();
        String basePath = sanitizePath(getPathValue(clazz));

        boolean classPermitAll = hasAnnotationBySimpleName(clazz, "PermitAll");
        boolean classDenyAll = hasAnnotationBySimpleName(clazz, "DenyAll");
        boolean classSecured = hasAnnotationBySimpleName(clazz, "Secured");
        Set<String> classRoles = getRolesAllowed(clazz);

        List<MethodRoute> routes = new ArrayList<>();
        for (Method method : clazz.getDeclaredMethods()) {
            HttpMethod httpMethod = resolveHttpMethod(method);
            if (httpMethod == null) {
                continue;
            }
            String subPath = sanitizePath(getPathValue(method));
            String fullPath = combinePaths(basePath, subPath);

            boolean methodPermitAll = hasAnnotationBySimpleName(method, "PermitAll");
            boolean methodDenyAll = hasAnnotationBySimpleName(method, "DenyAll");
            boolean methodSecured = hasAnnotationBySimpleName(method, "Secured");
            Set<String> methodRoles = getRolesAllowed(method);

            boolean effectivePermitAll = false;
            boolean effectiveDenyAll = false;
            boolean effectiveSecured = false;
            Set<String> effectiveRoles = Set.of();

            if (methodPermitAll) {
                effectivePermitAll = true;
            } else if (methodDenyAll) {
                effectiveDenyAll = true;
            } else if (!methodRoles.isEmpty()) {
                effectiveRoles = methodRoles;
                effectiveSecured = true;
            } else if (methodSecured) {
                effectiveSecured = true;
                effectiveRoles = classRoles;
            } else if (classDenyAll) {
                effectiveDenyAll = true;
            } else if (classPermitAll) {
                effectivePermitAll = true;
            } else {
                effectiveRoles = classRoles;
                effectiveSecured = classSecured || !classRoles.isEmpty();
            }

            boolean hasPathParams = fullPath.contains("{") && fullPath.contains("}");
            routes.add(new MethodRoute(
                    method,
                    httpMethod,
                    fullPath,
                    hasPathParams,
                    effectivePermitAll,
                    effectiveDenyAll,
                    effectiveSecured,
                    effectiveRoles
            ));
        }

        // Registrar rutas estáticas antes que rutas con parámetros ({id}) para evitar sombreado
        routes.sort(Comparator.comparing(MethodRoute::hasPathParams)
                .thenComparing(r -> -r.fullPath().length()));

        for (MethodRoute route : routes) {
            server.route(route.httpMethod(), route.fullPath(),
                    (req, res) -> invokeRoute(server, resource, route, req, res));
        }
    }

    private static void invokeRoute(JettraServer server, Object resource, MethodRoute route,
                                    HttpRequest req, HttpResponse res) {
        // 1. Evaluar restricciones de acceso (@DenyAll, @PermitAll, @Secured, @RolesAllowed)
        if (route.denyAll()) {
            res.status(HttpStatus.FORBIDDEN).json(Map.of(
                    "error", "Acceso denegado",
                    "message", "Este endpoint está bloqueado mediante @DenyAll",
                    "status", 403
            ));
            return;
        }

        if (!route.permitAll() && (route.secured() || !route.rolesAllowed().isEmpty())) {
            String authHeader = req.getHeader("Authorization");
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                res.status(HttpStatus.UNAUTHORIZED).json(Map.of(
                        "error", "Acreditación requerida",
                        "message", "Debe proveer un token Bearer JWT válido en Authorization",
                        "status", 401
                ));
                return;
            }
            Optional<JUser> userOpt = server.getSecurityService().validateTokenAndGetUser(authHeader);
            if (userOpt.isEmpty()) {
                res.status(HttpStatus.UNAUTHORIZED).json(Map.of(
                        "error", "Token inválido o expirado",
                        "status", 401
                ));
                return;
            }
            JUser user = userOpt.get();
            req.setAttribute("currentUser", user);

            if (!route.rolesAllowed().isEmpty() && !hasAnyRole(user, route.rolesAllowed())) {
                res.status(HttpStatus.FORBIDDEN).json(Map.of(
                        "error", "Permisos insuficientes",
                        "message", "Requiere alguno de los roles: " + String.join(", ", route.rolesAllowed()),
                        "requiredRoles", new ArrayList<>(route.rolesAllowed()),
                        "status", 403
                ));
                return;
            }
        }

        // 2. Resolver parámetros e invocar el método del recurso
        try {
            Method method = route.method();
            Parameter[] parameters = method.getParameters();
            Object[] args = new Object[parameters.length];
            String firstPathParamValue = null;

            for (int i = 0; i < parameters.length; i++) {
                Parameter p = parameters[i];
                Class<?> pType = p.getType();

                String pathParamName = getAnnotationStringValue(p, "PathParam");
                if (pathParamName != null) {
                    String raw = req.getPathParam(pathParamName);
                    if (firstPathParamValue == null) {
                        firstPathParamValue = raw;
                    }
                    args[i] = convertScalar(raw, pType);
                    continue;
                }

                String queryParamName = getAnnotationStringValue(p, "QueryParam");
                if (queryParamName != null) {
                    args[i] = convertScalar(req.getQueryParam(queryParamName), pType);
                    continue;
                }

                String headerParamName = getAnnotationStringValue(p, "HeaderParam");
                if (headerParamName != null) {
                    args[i] = convertScalar(req.getHeader(headerParamName), pType);
                    continue;
                }

                if (pType == HttpRequest.class) {
                    args[i] = req;
                    continue;
                }
                if (pType == HttpResponse.class) {
                    args[i] = res;
                    continue;
                }

                if (req.getBody().length > 0) {
                    if (pType == String.class) {
                        args[i] = req.getBodyAsString();
                    } else if (pType == byte[].class) {
                        args[i] = req.getBody();
                    } else {
                        args[i] = req.getBodyAsJson(pType);
                    }
                }
            }

            method.setAccessible(true);
            Object result = method.invoke(resource, args);

            if (res.isCommitted()) {
                return;
            }

            if (method.getReturnType() == void.class || method.getReturnType() == Void.class) {
                res.status(HttpStatus.NO_CONTENT).body("");
                return;
            }

            if (route.httpMethod() == HttpMethod.DELETE && result instanceof Boolean deleted) {
                if (deleted) {
                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("deleted", true);
                    if (firstPathParamValue != null) {
                        body.put("id", firstPathParamValue);
                    }
                    res.json(body);
                } else {
                    res.status(HttpStatus.NOT_FOUND).json(Map.of("error", "Recurso no encontrado"));
                }
                return;
            }

            if (result == null) {
                if (route.httpMethod() == HttpMethod.GET) {
                    res.status(HttpStatus.NOT_FOUND).json(Map.of("error", "Recurso no encontrado"));
                } else {
                    res.status(HttpStatus.NO_CONTENT).body("");
                }
                return;
            }

            if (route.httpMethod() == HttpMethod.GET
                    && "count".equalsIgnoreCase(method.getName())
                    && result instanceof Number) {
                res.json(Map.of("count", result));
                return;
            }

            if (route.httpMethod() == HttpMethod.POST) {
                res.status(HttpStatus.CREATED).json(result);
            } else {
                res.json(result);
            }
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof IllegalArgumentException) {
                res.status(HttpStatus.BAD_REQUEST).json(Map.of("error", cause.getMessage() != null ? cause.getMessage() : "Solicitud inválida"));
            } else {
                res.status(HttpStatus.INTERNAL_SERVER_ERROR).json(Map.of(
                        "error", "Error ejecutando recurso REST",
                        "message", cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName()
                ));
            }
        } catch (Exception e) {
            res.status(HttpStatus.BAD_REQUEST).json(Map.of(
                    "error", e.getMessage() != null ? e.getMessage() : "Error procesando solicitud"
            ));
        }
    }

    private static boolean hasAnyRole(JUser user, Set<String> requiredRoles) {
        if (user == null || user.jRoles() == null) {
            return false;
        }
        for (JRole r : user.jRoles()) {
            if (r != null && r.name() != null) {
                for (String req : requiredRoles) {
                    if (req.equalsIgnoreCase(r.name().trim())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static HttpMethod resolveHttpMethod(Method method) {
        for (Annotation a : method.getAnnotations()) {
            String name = a.annotationType().getSimpleName();
            if ("GET".equals(name)) return HttpMethod.GET;
            if ("POST".equals(name)) return HttpMethod.POST;
            if ("PUT".equals(name)) return HttpMethod.PUT;
            if ("DELETE".equals(name)) return HttpMethod.DELETE;
            if ("PATCH".equals(name)) return HttpMethod.PATCH;
        }
        return null;
    }

    private static String getPathValue(AnnotatedElement element) {
        return getAnnotationStringValue(element, "Path");
    }

    private static boolean hasAnnotationBySimpleName(AnnotatedElement element, String simpleName) {
        for (Annotation a : element.getAnnotations()) {
            if (simpleName.equals(a.annotationType().getSimpleName())) {
                return true;
            }
        }
        return false;
    }

    private static String getAnnotationStringValue(AnnotatedElement element, String simpleName) {
        for (Annotation a : element.getAnnotations()) {
            if (simpleName.equals(a.annotationType().getSimpleName())) {
                try {
                    Object val = a.annotationType().getMethod("value").invoke(a);
                    if (val != null) {
                        return val.toString();
                    }
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    private static Set<String> getRolesAllowed(AnnotatedElement element) {
        Set<String> roles = new LinkedHashSet<>();
        for (Annotation a : element.getAnnotations()) {
            if ("RolesAllowed".equals(a.annotationType().getSimpleName())) {
                try {
                    Object val = a.annotationType().getMethod("value").invoke(a);
                    if (val instanceof String[] arr) {
                        for (String s : arr) {
                            if (s != null && !s.isBlank()) {
                                roles.add(s.trim());
                            }
                        }
                    } else if (val instanceof String s && !s.isBlank()) {
                        roles.add(s.trim());
                    }
                } catch (Exception ignored) {
                }
            }
        }
        return roles;
    }

    private static String sanitizePath(String path) {
        if (path == null || path.isBlank()) return "";
        String p = path.trim();
        if (!p.startsWith("/")) p = "/" + p;
        if (p.endsWith("/") && p.length() > 1) p = p.substring(0, p.length() - 1);
        return p;
    }

    private static String combinePaths(String base, String sub) {
        if (base.isEmpty()) return sub.isEmpty() ? "/" : sub;
        if (sub.isEmpty() || "/".equals(sub)) return base;
        return base + sub;
    }

    private static Object convertScalar(String val, Class<?> type) {
        if (val == null) {
            if (type == int.class) return 0;
            if (type == long.class) return 0L;
            if (type == double.class) return 0.0;
            if (type == float.class) return 0.0f;
            if (type == boolean.class) return false;
            return null;
        }
        if (type == String.class) return val;
        if (type == int.class || type == Integer.class) return Integer.parseInt(val);
        if (type == long.class || type == Long.class) return Long.parseLong(val);
        if (type == double.class || type == Double.class) return Double.parseDouble(val);
        if (type == float.class || type == Float.class) return Float.parseFloat(val);
        if (type == boolean.class || type == Boolean.class) return Boolean.parseBoolean(val);
        return val;
    }
}
