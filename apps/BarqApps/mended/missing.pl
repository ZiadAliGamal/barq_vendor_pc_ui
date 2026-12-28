#!/usr/bin/perl
# missing.pl SOURCE: what 32-bit programs may call and the libraries do not have yet, for dlls/ntdll/loader.c (windows.patch).
# A function of Windows takes its arguments from the stack itself, so whoever answers in the place of a missing one has to know how many
# bytes they are. The import libraries of the compiler for Windows programs know that of each function (Name@12). Of those that are not
# there only a number goes into the list: 26 bits made from the name, and how many arguments it has in the other six.
use strict;
use warnings;

my $source = shift or die "missing.pl SOURCE\n";
my (%there, %anywhere, %bytes, %bad);
for my $spec (glob "$source/dlls/*/*.spec") {
    my ($library) = $spec =~ m{([^/]+)\.spec$};
    $there{lc $library} //= {};
    open my $in, '<', $spec or die "$spec: $!";
    while (<$in>) {
        next unless /^\s*(?:\d+|@)\s+(stdcall|stub|cdecl|varargs|extern|thiscall|fastcall)\b((?:\s+-\S+)*)\s+([A-Za-z_][\w@?\$]*)/;
        my ($kind, $flags, $name) = ($1, $2, $3);
        next if $kind eq 'stub' or $flags =~ /-arch=(?!\S*(?:i386|win32))/;
        $there{lc $library}{$name} = $anywhere{$name} = 1;
    }
}
for my $file (glob '/usr/i686-w64-mingw32/lib/lib*.a') {
    my ($library) = $file =~ m{/lib([^/]+)\.a$};
    # Some of them stand for many libraries together (onecore, windowsapp).
    my $known = $there{lc $library} // \%anywhere;
    for (`i686-w64-mingw32-nm $file 2>/dev/null`) {
        next unless / T _([A-Za-z]\w*)\@(\d+)$/;
        my ($name, $size) = ($1, $2);
        next if $known->{$name};
        $bad{$name} = 1 if $size % 4 or $size > 252 or defined $bytes{$name} && $bytes{$name} != $size;
        $bytes{$name} = $size;
    }
}
my @numbers;
for my $name (grep { !$bad{$_} } keys %bytes) {
    my $hash = 2166136261;
    $hash = (($hash ^ ord) * 16777619) & 0xffffffff for split //, $name;
    push @numbers, $hash & ~63 & 0xffffffff | $bytes{$name} / 4;
}
@numbers = sort { $a <=> $b } @numbers;
die "missing.pl: no import libraries\n" if @numbers < 1000;
open my $out, '>', "$source/dlls/ntdll/missing_x86.h" or die $!;
print $out "static const UINT missing_x86[] =\n{\n", map({ sprintf "    0x%08x,\n", $_ } @numbers), "};\n";
print scalar(@numbers), " functions that are not there yet\n";
