// What is missing in CoreFoundation itself. This library has to do without it, because CoreFoundation needs it from the first moment on.
#define TEXT(name, value) \
    __attribute__((visibility("default"))) const void *const name = __builtin___CFStringMakeConstantString(value);
TEXT(kCFURLQuarantinePropertiesKey, "NSURLQuarantinePropertiesKey")
