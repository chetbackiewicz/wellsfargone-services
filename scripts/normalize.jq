# Masks values that legitimately differ between runs: generated ids and timestamps.
# A timestamp is only masked when it really is an ISO-8601 string, so a serialization
# change (epoch number, [y,m,d] array) still shows up as a diff.
def iso: type == "string" and test("^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]+)?(Z|[+-][0-9]{2}:?[0-9]{2})?$");

walk(
  if type == "object" then
    with_entries(
      if .key == "id" and (.value | type) == "number" then .value = "<id>"
      elif (.key | IN("timestamp", "createdAt", "updatedAt")) and (.value | iso) then .value = "<timestamp>"
      else . end)
  else . end)
