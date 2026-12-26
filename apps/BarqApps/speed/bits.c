/* A 32-bit program that says that it runs: "barq-speed works" cannot know that of itself. */
#include <stdio.h>

int main(void) { return puts("@32 yes") < 0; }
