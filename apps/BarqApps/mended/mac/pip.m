// A framework that the layer does not have: the small window over the others that a film goes on in. Players that are linked to it do not
// start without its class; here the film stays where it is.
#include <stddef.h>
@interface NSViewController @end
__attribute__((visibility("default"))) @interface PIPViewController : NSViewController
@property(nonatomic, assign) id delegate, replacementWindow, replacementView;
@property(nonatomic, copy) id name;
@property(nonatomic) signed char playing;
@end
@implementation PIPViewController
@synthesize delegate, replacementWindow, replacementView, name, playing;
- (void)presentViewControllerAsPictureInPicture:(id)controller {}
- (void)dismissViewController:(id)controller {}
@end
