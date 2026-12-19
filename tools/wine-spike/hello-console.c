/*
 * Minimal Windows ARM64 console test program for the Phase 4 runtime gate.
 * It only writes to stdout and exits. It is compiled in CI but not executed
 * until a physical-device runtime test is deliberately scheduled.
 */
#include <stdio.h>

int main(void)
{
    printf("DirectRun Windows ARM64 console test\n");
    return 0;
}
