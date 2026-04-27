#!/bin/bash

set -e

echo "🔧 Building gitwrap..."

# Resolve project root (script is inside script/)
DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$DIR"

# Build jar
mvn -q clean package -DskipTests

echo "📦 Build complete"

# Ensure ~/bin exists
mkdir -p "$HOME/bin"

echo "⚙️ Installing gitwrap to ~/bin..."

# Create wrapper script
cat > "$HOME/bin/gitwrap" <<EOF
#!/bin/bash
java -jar "$DIR/target/gitwrap.jar" "\$@"
EOF

# Make executable
chmod +x "$HOME/bin/gitwrap"

# Detect shell config file
if [ -n "$ZSH_VERSION" ]; then
  SHELL_RC="$HOME/.zshrc"
elif [ -n "$BASH_VERSION" ]; then
  SHELL_RC="$HOME/.bashrc"
else
  SHELL_RC="$HOME/.profile"
fi

echo "🔍 Using shell config: $SHELL_RC"

# Add PATH only if not already present
if ! grep -q 'export PATH="$HOME/bin:$PATH"' "$SHELL_RC" 2>/dev/null; then
  echo 'export PATH="$HOME/bin:$PATH"' >> "$SHELL_RC"
  echo "🔗 Added ~/bin to PATH in $SHELL_RC"
else
  echo "ℹ️ ~/bin already in PATH"
fi

echo ""
echo "✅ Installation complete!"
echo ""
echo "👉 Run:"
echo "source $SHELL_RC"
echo ""
echo "Then try:"
echo "gitwrap status"
echo "gitwrap clean --dry-run"