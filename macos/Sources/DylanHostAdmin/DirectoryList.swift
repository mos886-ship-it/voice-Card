import SwiftUI

struct DirectoryList<Item: Identifiable, Headings: View, Row: View>: View {
    let items: [Item]
    let searchPrompt: String
    @ViewBuilder let headings: () -> Headings
    let matches: (Item, String) -> Bool
    @ViewBuilder let row: (Item) -> Row

    @State private var query = ""
    @State private var page = 0
    private let pageSize = 50

    var body: some View {
        let search = query.trimmingCharacters(in: .whitespacesAndNewlines)
        let results = search.isEmpty ? items : items.filter { matches($0, search) }
        let pageCount = max(1, (results.count + pageSize - 1) / pageSize)
        let current = min(page, pageCount - 1)
        let first = current * pageSize
        let last = min(first + pageSize, results.count)

        VStack(alignment: .leading, spacing: 8) {
            TextField(searchPrompt, text: $query)
                .textFieldStyle(.roundedBorder)
                .accessibilityLabel(searchPrompt)
            headings()
                .font(DashboardTypography.note.weight(.semibold))
                .foregroundStyle(.secondary)
                .padding(.horizontal, 8)
            Divider()
            if results.isEmpty {
                ContentUnavailableView(
                    search.isEmpty ? "暫無資料" : "找不到符合的資料",
                    systemImage: search.isEmpty ? "tray" : "magnifyingglass"
                )
                .frame(maxHeight: .infinity)
            } else {
                ScrollView {
                    LazyVStack(spacing: 4) {
                        ForEach(results[first..<last]) { item in row(item) }
                    }
                }
                .id("\(current):\(search)")
            }
            Divider()
            HStack {
                Text(results.isEmpty ? "0 筆" : "第 \(first + 1)–\(last) 筆，共 \(results.count.formatted()) 筆")
                    .foregroundStyle(.secondary)
                Spacer()
                Button("上一頁") { page = current - 1 }.disabled(current == 0)
                Text("\(current + 1) / \(pageCount)").monospacedDigit()
                Button("下一頁") { page = current + 1 }.disabled(current + 1 >= pageCount)
            }
            .font(DashboardTypography.note)
        }
        .frame(maxHeight: .infinity, alignment: .topLeading)
        .onChange(of: query) { page = 0 }
        .onChange(of: pageCount) { page = min(page, pageCount - 1) }
    }
}
