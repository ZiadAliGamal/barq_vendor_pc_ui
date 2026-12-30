# The look of Barq OS, on top of the base's desktop (vendor/pc/ui/pc_ui.mk). Inherit from the product makefile:
#   $(call inherit-product, vendor/barq/ui/barq_ui.mk)
BARQ_UI_DIR := vendor/barq/ui

# Every folder of overlay/: looks, icons, Arabic and names, one overlay for each app.
PRODUCT_PACKAGES += $(foreach m,$(wildcard $(BARQ_UI_DIR)/overlay/*/AndroidManifest.xml),$(notdir $(patsubst %/,%,$(dir $(m)))))

# Our wallpapers in Wallpaper & style, in place of the photos (wallpapers/make_wallpapers.py draws them before the build).
PRODUCT_PACKAGES += BarqWallpapers

# The browser: stands for Google Chrome of the Ubuntu part (apps/BarqBrowser).
PRODUCT_PACKAGES += BarqBrowser

# Settings that no overlay can reach, written once on the first start.
PRODUCT_COPY_FILES += \
    $(BARQ_UI_DIR)/defaults/barq-defaults.rc:$(TARGET_COPY_OUT_PRODUCT)/etc/init/barq-defaults.rc \
    $(BARQ_UI_DIR)/defaults/barq-defaults.sh:$(TARGET_COPY_OUT_PRODUCT)/bin/barq-defaults.sh \
    $(BARQ_UI_DIR)/defaults/barq-room.sh:$(TARGET_COPY_OUT_PRODUCT)/bin/barq-room.sh

# Arabic in Google Sans (OFL): the font, and with patches/ the line in fonts_customization.xml that names it.
PRODUCT_COPY_FILES += \
    $(BARQ_UI_DIR)/fonts/GoogleSans-Regular.ttf:$(TARGET_COPY_OUT_PRODUCT)/fonts/GoogleSans-Regular.ttf \
    $(BARQ_UI_DIR)/fonts/OFL.txt:$(TARGET_COPY_OUT_PRODUCT)/etc/barq/licenses/GoogleSans-OFL.txt

# The boot animation, made by bootanimation/generate_bootanim.py (scripts/build_barq_iso_vm.sh runs it). Without
# the file the build falls back to another animation, so the ISO script stops when it is missing.
BARQ_BOOTANIMATION := $(BARQ_UI_DIR)/bootanimation/out/bootanimation.zip
ifneq ($(wildcard $(BARQ_BOOTANIMATION)),)
TARGET_BOOTANIMATION := $(BARQ_BOOTANIMATION)
endif
