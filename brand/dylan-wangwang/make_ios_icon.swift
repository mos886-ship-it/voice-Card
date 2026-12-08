// 王王 iOS app icon: cream (source background) square 1024, dog head (cropped to its ink) centred at ~72%, no alpha.
// usage: swift make_ios_icon.swift wangwang-icon.png out.png [fraction]
import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers

let args = CommandLine.arguments
let src = URL(fileURLWithPath: args[1]), dst = URL(fileURLWithPath: args[2])
let fraction = args.count > 3 ? Double(args[3])! : 0.72

guard let isrc = CGImageSourceCreateWithURL(src as CFURL, nil),
      let img = CGImageSourceCreateImageAtIndex(isrc, 0, nil) else { fatalError("read") }
let w = img.width, h = img.height
// read pixels to find the ink bounding box (anything clearly darker or redder than the cream)
var px = [UInt8](repeating: 0, count: w * h * 4)
let cs = CGColorSpaceCreateDeviceRGB()
let rctx = CGContext(data: &px, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: cs,
                     bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
rctx.draw(img, in: CGRect(x: 0, y: 0, width: w, height: h))
var minX = w, minY = h, maxX = 0, maxY = 0
for y in 0..<h {
    for x in 0..<w {
        let i = (y * w + x) * 4
        let r = Int(px[i]), g = Int(px[i + 1]), b = Int(px[i + 2])
        if r + g + b < 600 || (r - b > 60 && g < 160) {
            minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
        }
    }
}
// note: bitmap rows are bottom-up in this context; crop rect in CGImage space is top-down
let bw = maxX - minX + 1, bh = maxY - minY + 1
let crop = img.cropping(to: CGRect(x: minX, y: h - 1 - maxY, width: bw, height: bh))!
print("ink box \(bw)x\(bh) at \(minX),\(minY)")

let S = 1024
let out = CGContext(data: nil, width: S, height: S, bitsPerComponent: 8, bytesPerRow: S * 4, space: cs,
                    bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
// fill with the source's own cream (top-left pixel) so the crop has no visible edge
let c0 = (0 * w + 0) * 4
out.setFillColor(CGColor(red: Double(px[c0]) / 255, green: Double(px[c0 + 1]) / 255, blue: Double(px[c0 + 2]) / 255, alpha: 1))
print("background \(px[c0]),\(px[c0 + 1]),\(px[c0 + 2])")
out.fill(CGRect(x: 0, y: 0, width: S, height: S))
let scale = Double(S) * fraction / Double(max(bw, bh))
let dw = Double(bw) * scale, dh = Double(bh) * scale
out.interpolationQuality = .high
out.draw(crop, in: CGRect(x: (Double(S) - dw) / 2, y: (Double(S) - dh) / 2, width: dw, height: dh))
let result = out.makeImage()!
let dest = CGImageDestinationCreateWithURL(dst as CFURL, UTType.png.identifier as CFString, 1, nil)!
CGImageDestinationAddImage(dest, result, nil)
CGImageDestinationFinalize(dest)
print("wrote \(dst.path)")
