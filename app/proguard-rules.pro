# ConnectBot sshlib registers its Ed25519 JCA provider with class names built from the
# provider's package (Ed25519Provider.setup), and the JCA creates them by reflection.
# Keep those names so R8 doesn't move or rename them. sshlib ships no R8 rules.
-keep class org.connectbot.sshlib.crypto.ed25519.Ed25519Provider
-keep class org.connectbot.sshlib.crypto.ed25519.Ed25519KeyFactory { <init>(); }
-keep class org.connectbot.sshlib.crypto.ed25519.Ed25519KeyPairGenerator { <init>(); }

# Bouncy Castle loads its algorithms by class name too. Keep the ones ssh-mldsa44-ed25519 keys are made of,
# and let R8 drop the rest, which Bouncy Castle skips when missing.
-keep class org.bouncycastle.jcajce.provider.asymmetric.COMPOSITE* { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.CompositeSignatures* { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.compositesignatures.** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.MLDSA* { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.mldsa.** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.EdEC* { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.edec.** { *; }
-keep class org.bouncycastle.jcajce.provider.digest.SHA512* { *; }
-dontwarn javax.naming.**
