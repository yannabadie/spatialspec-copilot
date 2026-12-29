// Text of a picture with its places, read on this Mac by Apple's Vision framework. No network: the picture stays here.
//
//   read_text <picture> [x y width height]      one line per text: x, y, width, height, text (separated by tabs; pixels from the top left)
import AppKit
import Vision

let args = CommandLine.arguments
guard args.count >= 2, let image = NSImage(contentsOfFile: args[1]), var picture = image.cgImage(forProposedRect: nil, context: nil, hints: nil) else {
    FileHandle.standardError.write("no picture\n".data(using: .utf8)!); exit(2)
}
var left = 0.0, top = 0.0
if args.count >= 6, let x = Double(args[2]), let y = Double(args[3]), let w = Double(args[4]), let h = Double(args[5]), let part = picture.cropping(to: CGRect(x: x, y: y, width: w, height: h)) {
    picture = part; left = x; top = y
}
let request = VNRecognizeTextRequest(); request.recognitionLevel = .accurate; request.usesLanguageCorrection = false; request.recognitionLanguages = ["en-US"]
try VNImageRequestHandler(cgImage: picture, options: [:]).perform([request])
let width = Double(picture.width), height = Double(picture.height)
for found in request.results ?? [] {
    guard let best = found.topCandidates(1).first else { continue }
    let box = found.boundingBox
    print(String(format: "%.0f\t%.0f\t%.0f\t%.0f\t%@", left + box.minX * width, top + (1 - box.maxY) * height, box.width * width, box.height * height, best.string))
}
