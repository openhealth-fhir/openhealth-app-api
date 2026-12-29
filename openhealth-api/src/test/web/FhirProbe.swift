import Foundation

@main
struct Probe {
  static func main() async throws {
    let client = try FHIRClient(endpoint: CommandLine.arguments[1], bearer: "r4")
    let kinds = try await client.capabilities()
    precondition(kinds.count == RecordKind.allCases.count)
    let found = try await client.search("Synthetic")
    precondition(found.items.map(\.id) == ["p1"])
    let patient = try await client.patient("p1")
    precondition(patient.id == "p1")
    for kind in kinds {
      let page = try await client.records(kind, for: "p1")
      precondition(page.items.count == 1, kind.rawValue)
    }
  }
}
