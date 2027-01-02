#define main cloak_standalone_main
#include "../../main/cpp/cloak/cloak.c"
#undef main

#include <stdio.h>
#include <stdlib.h>

#define REQUIRE(condition, message) \
    do { \
        if (!(condition)) { \
            fprintf(stderr, "FAIL: %s (line %d): %s\n", __FILE__, __LINE__, message); \
            exit(EXIT_FAILURE); \
        } \
    } while (0)

static void test_android_listener_is_loopback_only(void) {
    int listener = socket(AF_INET, SOCK_STREAM, 0);
    REQUIRE(listener >= 0, "create Android-listener test socket");
    REQUIRE(bind_android_listener(listener, 0) == 0, "bind Android listener to an ephemeral port");

    struct sockaddr_in local;
    socklen_t local_len = sizeof(local);
    REQUIRE(getsockname(listener, (struct sockaddr *)&local, &local_len) == 0, "read Android-listener socket address");
    REQUIRE(local.sin_addr.s_addr == htonl(INADDR_LOOPBACK), "Android JNI socket must not bind to INADDR_ANY");
    REQUIRE(listen(listener, 1) == 0, "listen on Android loopback address");

    int client = socket(AF_INET, SOCK_STREAM, 0);
    REQUIRE(client >= 0, "create loopback client socket");
    struct sockaddr_in target;
    memset(&target, 0, sizeof(target));
    target.sin_family = AF_INET;
    target.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    target.sin_port = local.sin_port;
    REQUIRE(connect(client, (struct sockaddr *)&target, sizeof(target)) == 0, "loopback client reaches Android listener");

    int accepted = accept(listener, NULL, NULL);
    REQUIRE(accepted >= 0, "accept loopback client");
    close(accepted);
    close(client);
    close(listener);
}

static void test_standalone_cli_keeps_wildcard_binding(void) {
    int listener = socket(AF_INET, SOCK_STREAM, 0);
    REQUIRE(listener >= 0, "create CLI-listener test socket");
    REQUIRE(bind_cli_listener(listener, 0) == 0, "bind CLI listener to an ephemeral port");

    struct sockaddr_in local;
    socklen_t local_len = sizeof(local);
    REQUIRE(getsockname(listener, (struct sockaddr *)&local, &local_len) == 0, "read CLI-listener socket address");
    REQUIRE(local.sin_addr.s_addr == htonl(INADDR_ANY), "standalone CLI binding behavior must remain unchanged");
    close(listener);
}

static void test_listener_rejects_invalid_ports(void) {
    int listener = socket(AF_INET, SOCK_STREAM, 0);
    REQUIRE(listener >= 0, "create invalid-port test socket");
    errno = 0;
    REQUIRE(bind_android_listener(listener, -1) == -1, "negative port must be rejected");
    REQUIRE(errno == EINVAL, "invalid port reports EINVAL");
    close(listener);
}

int main(void) {
    test_android_listener_is_loopback_only();
    test_standalone_cli_keeps_wildcard_binding();
    test_listener_rejects_invalid_ports();
    puts("Cloak listener binding regression tests passed");
    return EXIT_SUCCESS;
}
