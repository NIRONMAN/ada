# The release tag carries the version read from the signed APK. All releases
# before this convention were built with versionCode 2.
latest_ada_version() {
  local tag
  tag=$(gh api "repos/$GH_REPO/releases/latest" --jq '.tag_name') || return 1
  if [[ "$tag" =~ ^ada-ci-[1-9][0-9]*-[1-9][0-9]*-v([1-9][0-9]{0,9})$ ]]; then
    local version=${BASH_REMATCH[1]}
    (( version >= 3 && version <= 2100000000 )) || return 1
    printf '%s\n' "$version"
  elif [[ "$tag" =~ ^ada-ci-[1-9][0-9]*-[1-9][0-9]*$ ]]; then
    printf '2\n'
  else
    echo '::error::Latest Ada release has an unrecognized version tag.' >&2
    return 1
  fi
}
